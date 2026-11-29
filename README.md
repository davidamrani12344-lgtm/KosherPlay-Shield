# מגן כשר / KosherPlay Shield — v2.7.5

מאגר פרטי. קוד המקור המלא של האפליקציה בגרסה 2.7.5.

## מבנה
- `app/src/main/` – קוד אנדרואיד (Java), מניפסט, משאבי res מלאים, והדף `assets/kosher_permissions.html`
- `server/` – endpoints ל-Vercel (שחזור קוד, בדיקת חתימות דיגיטליות, קודי שחרור) ו-`.env.example`
- `tools/check_secrets.py` – סקריפט אימות סודות לפני הפצה
- `build_v275.py` – סקריפט הידור, הרכבה ואריזה מאובטח

## ⚠️ מפתחות וסודות (Sanitization)
כל המפתחות והסודות במאגר זה מופיעים כפלייסהולדרים בלבד (`REPLACE_WITH_...`).
המפתחות האמיתיים מוזרקים אך ורק בזמן הבנייה דרך משתני סביבה (`RECOVERY_SECRET`, `DEVICE_API_KEY`, `API_BASE_URL`, `KEYSTORE_PATH` ועוד) ואינם נשמרים ב-Git.

## מודולים ורכיבים בגרסה 2.7.5
- **MainActivity & AppActivity** – ממשק ראשי מודרני וניהול מצבי יישומים.
- **KosherDeviceAdminReceiver & BootReceiver** – הגנת מנהל מכשיר והפעלה אוטומטית בעליית מערכת.
- **CodePaymentActivity & RegAfterResetActivity** – שילוב מודול תשלומים מובנה והגנת רישום לאחר איפוס יצרן.
- **DealerManager** – ניהול מיתוג ספקים דינמי (פיקס כשר, אם הכשרות, גולד, לייט ועוד).
- **LicenseManager** – ניהול רישיונות ושחרור בעלים מאובטח.
- **XiaomiHelper** – התאמות מיוחדות למכשירי שיאומי / MIUI למניעת השבתת הגנות ברקע.
- **משאבי res מלאים** – פריסות (layouts), סמלים וסמלילים רשמיים בכל רזולוציות ה-mipmap, מחרוזות וצבעים.
