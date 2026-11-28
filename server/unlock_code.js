// ===== קוד אישור לפתיחת אפליקציה – מגן כשר =====
// חישוב זהה בדיוק ל-UnlockCodes.codeFor / OwnerPin.hmacDigits באפליקציה.
// הבוט קורא לפונקציה הזו כשהבעלים לוחץ "אשר ל-30 דק'" או "אשר לצמיתות",
// ושולח לבעלים את הקוד (6 ספרות). המשתמש מקיש אותו במסך החסימה.
//
// ⚠️ המפתח: אותו RECOVERY_SECRET שבאפליקציה, ממשתנה סביבה ב-Vercel בלבד.
// ⚠️ אין להכניס לאפליקציה את SUPPORT_KEY או כל מפתח של השרת.

const crypto = require('crypto');

function utcDate(d = new Date()) {
  return d.toISOString().slice(0, 10).replace(/-/g, ''); // yyyyMMdd לפי UTC
}

function hmacDigits(secret, message, digits) {
  const h = crypto.createHmac('sha256', Buffer.from(secret, 'utf8')).update(message, 'utf8').digest();
  const off = h[h.length - 1] & 0x0f;
  const bin = ((h[off] & 0x7f) << 24) | (h[off + 1] << 16) | (h[off + 2] << 8) | h[off + 3];
  return String(bin % Math.pow(10, digits)).padStart(digits, '0');
}

/**
 * @param deviceId  מזהה המכשיר (מוצג למשתמש במסך החסימה)
 * @param pkg       שם החבילה של האפליקציה, למשל com.android.chrome
 * @param mode      '30' = ל-30 דקות, 'perm' = לצמיתות
 */
function unlockCode(secret, deviceId, pkg, mode, yyyymmdd = utcDate()) {
  if (mode !== '30' && mode !== 'perm') throw new Error('mode must be "30" or "perm"');
  return hmacDigits(secret, `unlock:${deviceId}:${pkg}:${mode}:${yyyymmdd}`, 6);
}

module.exports = { unlockCode, hmacDigits, utcDate };
