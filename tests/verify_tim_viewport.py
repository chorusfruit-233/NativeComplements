"""Offline compatibility check for the public TIM 4.1.0 (4050) reference APK.

Only inspect the manifest and the two pages' multi-window callbacks. No APK,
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
PAGES = {"SplashActivity": "classes.dex", "ChatActivity": "classes2.dex"}


def verify(apk, aapt2):
    assert sha256(apk) == SHA256, "Expected the pinned public TIM 4.1.0 (4050) APK"
    manifest = subprocess.check_output([str(aapt2), "dump", "xmltree", str(apk), "--file", "AndroidManifest.xml"],
                                       text=True, encoding="utf-8")
    assert 'package="com.tencent.tim"' in manifest
    assert re.search(r'android:versionCode\(\w+\)=4050\b', manifest)
    assert re.search(r'android:targetSdkVersion\(\w+\)=31\b', manifest)
    assert re.search(r'android:resizeableActivity\(\w+\)=true', manifest.split("E: activity ")[0])
    for page in PAGES:
        block, = [row for row in manifest.split("E: activity ")
                  if '"com.tencent.mobileqq.activity.' + page + '"' in row]
        changes = re.search(r'android:configChanges\(\w+\)=(0x[0-9a-f]+)', block)
        # CONFIG_SCREEN_LAYOUT | CONFIG_SCREEN_SIZE | CONFIG_SMALLEST_SCREEN_SIZE
        assert changes and int(changes[1], 16) & 0xd00 == 0xd00, page
        assert not re.search(r'android:resizeableActivity\(\w+\)=false', block), page

    with zipfile.ZipFile(apk) as archive:
        for page, entry in PAGES.items():
            owner = QQ + "activity/" + page + ";"
            dex.TARGETS = {owner, BASE}
            data = dex.Dex(archive.read(entry))
            body = data.instructions(owner, "onMultiWindowModeChanged", "(Z)V")
            calls = [i["method"] for i in body if "method" in i]
            receivers = [m["owner"] for m in calls if m["name"] == "onMultiWindowModeChanged" and m["descriptor"] == "(Z)V"]
            assert receivers[:2] == [BASE, FRAGMENT], page
            if page == "SplashActivity":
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
