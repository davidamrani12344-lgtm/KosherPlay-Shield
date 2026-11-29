// ===== כלי תמיכה: הפקת קודים לפי מזהה מכשיר – מגן כשר =====
// POST /api/support/codes
// Header:  x-support-key: <SUPPORT_KEY>          (רק לצוות התמיכה – לעולם לא באפליקציה)
// Body:    { "deviceId": "...", "type": "recovery" | "unlock" | "payment",
//            "packageName": "com.android.chrome",  // רק ל-unlock
//            "mode": "30" | "perm" }                // רק ל-unlock
//
// החישובים זהים בדיוק לאפליקציה (OwnerPin.hmacDigits):
//   recovery → 8 ספרות, HMAC("<deviceId>:<yyyyMMdd UTC>")            – תקף היום (ואתמול), חד-פעמי
//   unlock   → 6 ספרות, HMAC("unlock:<deviceId>:<pkg>:<mode>:<date>") – תקף היום (ואתמול), חד-פעמי
//   payment  → 6 ספרות, HMAC("PAYMENT:<deviceId>")                   – קוד הפעלה קבוע למכשיר
// כל הפקה נרשמת בלוג (console) לצורך מעקב.

const crypto = require('crypto');
const { hmacDigits, utcDate } = require('../../unlock_code.js');

function safeEqual(a, b) {
  const A = Buffer.from(String(a || '')), B = Buffer.from(String(b || ''));
  return A.length === B.length && A.length > 0 && crypto.timingSafeEqual(A, B);
}

module.exports = async (req, res) => {
  if (req.method !== 'POST') return res.status(405).json({ error: 'POST only' });
  if (!process.env.SUPPORT_KEY || !process.env.RECOVERY_SECRET) {
    return res.status(500).json({ error: 'server_not_configured' });
  }
  if (!safeEqual(req.headers['x-support-key'], process.env.SUPPORT_KEY)) {
    return res.status(401).json({ error: 'unauthorized' });
  }
  const b = typeof req.body === 'string' ? JSON.parse(req.body || '{}') : (req.body || {});
  const deviceId = String(b.deviceId || '').trim().toLowerCase();
  if (!/^[0-9a-f]{8,32}$/.test(deviceId)) return res.status(400).json({ error: 'deviceId לא תקין' });

  const S = process.env.RECOVERY_SECRET;
  const today = utcDate();
  let code, note;
  switch (b.type) {
    case 'recovery':
      code = hmacDigits(S, `${deviceId}:${today}`, 8);
      note = 'קוד שחזור – תקף היום, פעם אחת. אחריו הבעלים חייב להגדיר קוד חדש.';
      break;
    case 'unlock': {
      const pkg = String(b.packageName || '').trim();
      const mode = b.mode === 'perm' ? 'perm' : '30';
      if (!/^[a-zA-Z0-9_.]{3,200}$/.test(pkg)) return res.status(400).json({ error: 'packageName לא תקין' });
      code = hmacDigits(S, `unlock:${deviceId}:${pkg}:${mode}:${today}`, 6);
      note = mode === 'perm' ? `פתיחה לצמיתות של ${pkg} – תקף היום, פעם אחת.`
                             : `פתיחה ל-30 דקות של ${pkg} – תקף היום, פעם אחת.`;
      break;
    }
    case 'payment':
      code = hmacDigits(S, `PAYMENT:${deviceId}`, 6);
      note = 'קוד הפעלה למכשיר הזה בלבד (אפשר להקליד גם עם KP לפני הקוד).';
      break;
    default:
      return res.status(400).json({ error: 'type חייב להיות recovery / unlock / payment' });
  }
  console.log(JSON.stringify({ at: new Date().toISOString(), type: b.type, deviceId, pkg: b.packageName || null }));
  return res.status(200).json({ deviceId, type: b.type, code, note });
};
