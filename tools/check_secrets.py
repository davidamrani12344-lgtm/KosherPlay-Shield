#!/usr/bin/env python3
"""בדיקה לפני הפצה: מוודא שהמפתחות הוזרקו ל-APK.
שימוש:  python3 tools/check_secrets.py KosherPlay_Shield.apk
יוצא עם שגיאה (קוד 1) אם נשאר באפליקציה סימון REPLACE_WITH_... – אסור להפיץ APK כזה.
"""
import re, sys, zipfile

apk = sys.argv[1]
z = zipfile.ZipFile(apk)
dex = b"".join(z.read(n) for n in z.namelist() if n.endswith(".dex"))
left = sorted(set(m.decode() for m in re.findall(rb"(?:https://)?REPLACE_WITH_[A-Z_]+", dex)))
if left:
    print("❌ אסור להפיץ! המפתחות לא הוזרקו:")
    for x in left:
        print("   -", x)
    sys.exit(1)
print("✅ כל המפתחות הוזרקו (לא נמצאו סימוני REPLACE_WITH).")
