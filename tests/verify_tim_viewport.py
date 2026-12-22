"""Offline compatibility check for the public TIM 4.1.0 (4050) reference APK.

Inspect manifest, page callbacks and the application density check. No APK,
device logs or account data are needed in the repository. This cannot identify
the sender of a signal on a phone.
"""
import argparse
import os
from pathlib import Path
import re
import subprocess
import zipfile

import verify_signal_target as dex
from verify_lineage_fajita_target import sha256

SHA256 = "5e126598722a743a5464907ec222d58a878e5088d9c8cbd92b86fa56fac58c83"
QQ = "Lcom/tencent/mobileqq/"
BASE = QQ + "app/QBaseActivity;"
FRAGMENT = QQ + "fragment/QPublicBaseFragment;"
PAGES = {"SplashActivity": ("classes.dex", 0x40000da4), "ChatActivity": ("classes2.dex", 0xda4)}
APPLICATION = "Lcom/tencent/common/app/BaseApplicationImpl;"
METRICS = QQ + "app/utils/GlobalDisplayMetricsManager;"


def verify_density_callback(data):
    """Check if equal display densities can enter this one restart path."""
    app = data.instructions(APPLICATION, "onConfigurationChanged", "(Landroid/content/res/Configuration;)V")
    signature = "(Landroid/content/res/Configuration;Landroid/content/Context;)V"
    assert any(i.get("method") == {"owner": METRICS, "name": "checkChangeOfSysDensity",
                                   "descriptor": signature} for i in app)
    body = data.instructions(METRICS, "checkChangeOfSysDensity", signature)
    # In this pinned APK the final two density values are read by iget and compared by if-eq.
    loads = [i for i in body if i.get("field", {}).get("name") == "densityDpi"]
    old, new = loads[0], loads[-1]
    assert old["field"]["owner"] == "Landroid/util/DisplayMetrics;"
    assert new["field"]["owner"] == "Landroid/content/res/Configuration;"
    assert old["opcode"] == new["opcode"] == "52"
    branch = body[body.index(new) + 1]
    assert branch["opcode"] == "32"
    registers = {(insn["units"][0] >> 8) & 15 for insn in (old, new)}
    assert len(registers) == 2 and registers == {branch["units"][0] >> 12, (branch["units"][0] >> 8) & 15}
    equal = branch["offset"] + branch["units"][1]
    assert any(i["offset"] == equal and i["opcode"] == "0e" for i in body)
    calls = [i["offset"] for i in body if i.get("method") == {"owner": METRICS, "name": "killProcess", "descriptor": "()V"}]
    assert len(calls) == 2 and all(branch["offset"] < offset < equal for offset in calls)
    print("PASS: TIM 4050 Application density check returns on equal DPI before either restart call")


def verify(apk, aapt2):
    assert sha256(apk) == SHA256, "Expected the pinned public TIM 4.1.0 (4050) APK"
    manifest = subprocess.check_output([str(aapt2), "dump", "xmltree", str(apk), "--file", "AndroidManifest.xml"],
                                       text=True, encoding="utf-8")
    assert 'package="com.tencent.tim"' in manifest
    assert re.search(r'android:versionCode\(\w+\)=4050\b', manifest)
    assert re.search(r'android:targetSdkVersion\(\w+\)=31\b', manifest)
    assert re.search(r'android:resizeableActivity\(\w+\)=true', manifest.split("E: activity ")[0])
    for page, (_, mask) in PAGES.items():
        block, = [row for row in manifest.split("E: activity ")
                  if '"com.tencent.mobileqq.activity.' + page + '"' in row]
        changes = re.search(r'android:configChanges\(\w+\)=(0x[0-9a-f]+)', block)
        # CONFIG_SCREEN_LAYOUT | CONFIG_SCREEN_SIZE | CONFIG_SMALLEST_SCREEN_SIZE
        assert changes and int(changes[1], 16) == mask and mask & 0xd00 == 0xd00, page
        assert not re.search(r'android:resizeableActivity\(\w+\)=false', block), page

    with zipfile.ZipFile(apk) as archive:
        for page, (entry, _) in PAGES.items():
            owner = QQ + "activity/" + page + ";"
            dex.TARGETS = {owner, BASE, APPLICATION, METRICS}
            data = dex.Dex(archive.read(entry))
            body = data.instructions(owner, "onMultiWindowModeChanged", "(Z)V")
            calls = [i["method"] for i in body if "method" in i]
            receivers = [m["owner"] for m in calls if m["name"] == "onMultiWindowModeChanged" and m["descriptor"] == "(Z)V"]
            assert receivers[:2] == [BASE, FRAGMENT], page
            if page == "SplashActivity":
                verify_density_callback(data)
                assert QQ + "activity/home/MainFragment;" in receivers
                query = data.instructions(BASE, "isInMultiWindow", "()Z")
                assert any(i.get("method") == {"owner": "Landroid/app/Activity;", "name": "isInMultiWindowMode",
                                               "descriptor": "()Z"} for i in query)
    print("PASS: TIM 4050 resize support, main/chat callbacks, fragment dispatch and Activity.isInMultiWindowMode")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--aapt2", type=Path)
    args = parser.parse_args()
    tool = args.aapt2 or Path(os.environ["ANDROID_HOME"]) / "build-tools/36.1.0" / ("aapt2.exe" if os.name == "nt" else "aapt2")
    verify(args.apk, tool)
