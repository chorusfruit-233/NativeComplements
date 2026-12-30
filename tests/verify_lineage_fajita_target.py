"""Re-read the supplied fajita ROM's components; ABI evidence is not a device test.

Extract system/build.prop, system/framework, Telecom, SystemUI and TrebuchetQuickStep
from the system image and pass their common parent with --root. Use --rom to verify
the official OTA as well. AAPT2 comes from --aapt2 or ANDROID_HOME/build-tools/36.1.0.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import zipfile
import verify_signal_target as dex
import verify_systemui15_target as systemui
from verify_navbar_target import dex_views

SPEC = Path(__file__).resolve().parent / "target/lineage-fajita-20261110.json"
DECEMBER = SPEC.with_name("lineage-fajita-20261215.json")
DECEMBER_29 = SPEC.with_name("lineage-fajita-20261229.json")


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def load_spec(root):
    base = json.loads(SPEC.read_text(encoding="utf-8"))
    update = json.loads(DECEMBER.read_text(encoding="utf-8"))
    # Select one complete build. Never accept a mixture of individually known files.
    framework = sha256(root / base["artifacts"]["framework"]["path"])
    if framework == base["artifacts"]["framework"]["sha256"]:
        return base
    assert framework == update["artifacts"]["framework"]["sha256"], "unknown fajita framework.jar"
    # 12/15 and 12/29 share the framework and services binaries. Select the
    # complete artifact set by build.prop before verifying every file and stream.
    props = (root / "system/build.prop").read_text(encoding="utf-8").splitlines()
    latest = json.loads(DECEMBER_29.read_text(encoding="utf-8"))
    if "ro.lineage.version=" + latest["build_properties"]["ro.lineage.version"] in props:
        for label in ("framework", "services"):
            assert latest["artifacts"][label] == update["artifacts"][label], label
        for name in ("target", "artifacts", "rom", "build_properties"):
            update[name] = latest[name]
    assert base["artifacts"].keys() == update["artifacts"].keys()
    # DEX index renumbering can change raw code units. Keep the exact symbolic calls,
    # field accesses, declared members, flags and inheritance from the first build.
    overrides = update["instruction_overrides"].copy()
    for check in base["code_evidence"]:
        key = "{artifact}:{owner}#{name}{descriptor}".format(**check)
        if key in overrides:
            check["instruction_sha256"] = overrides.pop(key)
    assert not overrides, ("unknown native method overrides", list(overrides))
    for label, classes in update["classes"].items():
        assert not base["classes"][label].keys() & classes.keys(), ("duplicate native classes", label)
        base["classes"][label].update(classes)
    base["checks"].extend(update["checks"])
    for name in ("target", "artifacts", "rom", "build_properties", "window_probes"):
        base[name] = update[name]
    return base


def check_build(spec, root, rom):
    if rom is not None:
        assert sha256(rom) == spec["rom"]["sha256"], "OTA SHA256 does not match the selected build"
        print(f"PASS: official OTA SHA256 {spec['rom']['sha256']}")
    if "build_properties" in spec:
        props = (root / "system/build.prop").read_text(encoding="utf-8").splitlines()
        for name, value in spec["build_properties"].items():
            assert [p for p in props if p.startswith(name + "=")] == [name + "=" + value], name
        print("PASS: LineageOS device, version, SDK, patch level and incremental build")


def instruction_hash(instructions):
    return hashlib.sha256(json.dumps(instructions, sort_keys=True, separators=(",", ":")).encode()).hexdigest()


def read_archives(spec, root):
    classes, streams = {}, {}
    for label, artifact in spec["artifacts"].items():
        path = root / artifact["path"]
        assert sha256(path) == artifact["sha256"], (label, "SHA256 mismatch")
        targets = set(spec["classes"].get(label, {}))
        if not targets:
            continue
        dex.TARGETS = targets
        methods = spec["code_evidence"] + spec.get("window_probes", [])
        required = {(c["owner"], c["name"], c["descriptor"]) for c in methods if c["artifact"] == label}
        with zipfile.ZipFile(path) as archive:
            for name in archive.namelist():
                if not re.fullmatch(r"classes\d*\.dex", name):
                    continue
                for data in dex_views(archive.read(name)):
                    for owner, cls in data.classes.items():
                        assert (label, owner) not in classes, (label, "duplicate definition", owner)
                        classes[label, owner] = cls
                    for key in required & data.code.keys():
                        streams[label, *key] = data.instructions(*key)
    return classes, streams


def verify_window_probes(probes, streams):
    """Confirm how this build delivers real task state and display dimensions to clients."""
    methods, calls, fields = {}, {}, {}
    for probe in probes:
        name = probe["name"]
        key = probe["artifact"], probe["owner"], name, probe["descriptor"]
        body = streams[key]
        assert name not in calls and instruction_hash(body) == probe["instruction_sha256"], key
        methods[name] = [i["method"] for i in body if "method" in i]
        calls[name] = [method["name"] for method in methods[name]]
        fields[name] = [i["field"]["name"] for i in body if "field" in i]

    activity = calls["performActivityConfigurationChanged"]
    assert activity.index("handleWindowingModeChangeIfNeeded") < activity.index("updateResourcesForActivity") < activity.index("onConfigurationChanged")
    mode = calls["handleWindowingModeChangeIfNeeded"]
    assert mode[0] == "getWindowingMode" and mode[-3:] == ["inMultiWindowMode", "inMultiWindowMode", "dispatchMultiWindowModeChanged"]
    assert calls["dispatchMultiWindowModeChanged"][-1] == "onMultiWindowModeChanged"
    # The Android bridge must reach apps that implement only the original boolean callback.
    assert methods["onMultiWindowModeChanged"] == [
        {"owner": "Landroid/app/Activity;", "name": "onMultiWindowModeChanged", "descriptor": "(Z)V"}
    ]
    assert fields["dispatchMultiWindowModeChanged"][0] == fields["isInMultiWindowMode"][0] == "mIsInMultiWindowMode"
    assert "getMaxBounds" in calls["shouldReportMaxBounds"]
    for method, lookup in (("getRealSize", "getMaxBounds"), ("getRealMetrics", "getMaxBoundsMetrics")):
        assert calls[method].index("shouldReportMaxBounds") < calls[method].index(lookup)
    # TIM's pre-entry layout must reach both Activity and Application configuration checks.
    assert calls["shouldReportChange"][0] == "diffPublicOnly"
    assert "handleConfigurationChangedInner" in calls["handleConfigurationChanged"]
    process = calls["handleConfigurationChangedInner"]
    assert process.index("diffPublicOnly") < process.index("performConfigurationChanged")
    assert calls["resolveLeafTaskOnlyOverrideConfigs"][-1] == "computeFreeformBounds"
    assert methods["getInsetsState"] == [
        {"owner": "Lcom/android/server/wm/WindowState;", "name": "getInsetsState", "descriptor": "(Z)Landroid/view/InsetsState;"}
    ]
    assert calls["enforceInsetsPolicyForTarget"][-5:] == ["isFloating", "captionBar", "ime", "<init>", "set"]
    assert {"mSeq", "mSources", "mDisplayFrame"} <= set(fields["set"])
    assert calls["set"].index("removeAt") < calls["set"].index("put")
    # A shell task can have a different live root. Check both accessors on this ROM.
    for name, descriptor in (("getRootActivity", "(ZZ)"), ("topRunningActivity", "(Z)"), ("isRootOfTask", "(Z)")):
        method, = methods[name]
        assert method["name"] == ("getRootActivity" if name == "isRootOfTask" else name)
        assert method["descriptor"] == descriptor + "Lcom/android/server/wm/ActivityRecord;"
    assert fields["getRawInsetsState"] == ["mState"]
    if "computeScreenConfiguration" in calls:
        portrait = calls["computeScreenConfiguration"]
        assert portrait.index("setMaxBounds") < portrait.index("setBounds") < portrait.index("computeScreenAppConfiguration")
        assert calls["updateDisplayFrames"][-1] == "update"
        assert calls["simulateLayoutDisplay"][-2:] == ["createSimulatedSource", "addSource"]
    if "recycleTask" in calls:
        inner = calls["startActivityInner"]
        assert inner.index("resolveReusableTask") < inner.index("isAllowedToStart") < inner.index("recycleTask")
        recycle = calls["recycleTask"]
        assert recycle.index("setTargetRootTaskIfNeeded") < recycle.index("complyActivityFlags")
        assert "resetTaskIfNeeded" in calls["complyActivityFlags"] and "performClearTop" in calls["complyActivityFlags"]
        assert "isStartResultSuccessful" in calls["handleStartResult"]
        recent = calls["startActivityFromRecents"]
        assert recent.index("anyTaskForId") < recent.index("moveTaskToFrontLocked")
    assert calls["scheduleConfigurationChanged"][-1] == "scheduleTransactionItem"
    assert calls["dispatchConfiguration"][-1] == "scheduleClientTransactionItem"
    assert calls["applyTransform"][-4:] == ["setMatrix", "setWindowCrop", "setCornerRadius", "applyTransaction"]
    print(f"PASS: {len(probes)} configuration, multi-window callback, display and task launch/Back instruction streams")


def verify(spec, root, aapt2, rom=None):
    check_build(spec, root, rom)
    classes, streams = read_archives(spec, root)
    for label, owners in spec["classes"].items():
        for owner, parent in owners.items():
            assert classes[label, owner]["superclass"] == parent, (label, "native inheritance", owner)
    for check in spec["checks"]:
        key = "type" if check["kind"] == "fields" else "descriptor"
        rows = classes[check["artifact"], check["owner"]][check["kind"]]
        matches = [m for m in rows if m["name"] == check["name"] and m[key] == check["descriptor"]]
        assert len(matches) == 1 and matches[0]["access_flags"] == check["access_flags"], check
    for check in spec["absent"]:
        owner = check["owner"]
        while owner not in (None, "Ljava/lang/Object;"):
            cls = classes[check["artifact"], owner]
            assert not any(m["name"] == check["name"] for m in cls[check["kind"]]), check
            owner = cls["superclass"]
    for check in spec["code_evidence"]:
        instructions = streams[check["artifact"], check["owner"], check["name"], check["descriptor"]]
        assert instruction_hash(instructions) == check["instruction_sha256"], ("native instructions", check["owner"], check["name"])
        calls = [ins["method"] for ins in instructions if "method" in ins]
        accesses = [dict(opcode=ins["opcode"], **ins["field"]) for ins in instructions if "field" in ins]
        assert calls == check["calls"] and accesses == check["field_accesses"], check
    if "window_probes" in spec:
        verify_window_probes(spec["window_probes"], streams)
    # Verify the actual package and process identities, not the APK filename.
    for label, attributes in spec["manifest_attributes"].items():
        output = subprocess.check_output([str(aapt2), "dump", "xmltree", str(root / spec["artifacts"][label]["path"]),
                                          "--file", "AndroidManifest.xml"], text=True, encoding="utf-8")
        for attribute in attributes:
            assert re.search(attribute, output), (label, "native manifest", attribute)
    systemui.verify(root / spec["artifacts"]["systemui"]["path"])
    print(f"PASS: {spec['target']}: {len(spec['artifacts'])} component hashes, {len(spec['checks'])} exact members, "
          f"{len(spec['code_evidence'])} native instruction/call/field streams and package/process manifests")
    print("PASS: native focus, finish layers, split/freeform bars, Binder outputs, visibility, launcher input/theme/icons/recents/taskbar and Telecom filtering evidence")
    print("UNVERIFIED: ART Hook execution, device settings, input/rendering, call delivery and disable/reboot restoration")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--rom", type=Path, help="Signed OTA ZIP for the selected build")
    parser.add_argument("--aapt2", type=Path)
    args = parser.parse_args()
    aapt2 = args.aapt2 or Path(os.environ.get("ANDROID_HOME", "")) / "build-tools/36.1.0" / ("aapt2.exe" if os.name == "nt" else "aapt2")
    assert aapt2.is_file(), "Set --aapt2 or ANDROID_HOME"
    verify(load_spec(args.root), args.root, aapt2, args.rom)


if __name__ == "__main__":
    main()
