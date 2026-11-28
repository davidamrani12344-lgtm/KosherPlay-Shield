// ===== קוד שחזור לתמיכה – מגן כשר =====
// חישוב זהה בדיוק ל-OwnerPin.recoveryCodeFor באפליקציה.
// שימוש כ-endpoint ב-Vercel:  GET /api/recovery?deviceId=5b1c7bd33c42894e
// ⚠️ להגן על ה-endpoint! (סיסמת תמיכה / רק לצוות) – אחרת כל אחד יוכל לייצר קוד שחרור.
// ⚠️ המפתח נשמר כמשתנה סביבה RECOVERY_SECRET ב-Vercel – לא בקוד.

const crypto = require('crypto');

function utcDate(d = new Date()) {
  return d.toISOString().slice(0, 10).replace(/-/g, ''); // yyyyMMdd לפי UTC
}

function recoveryCode(secret, deviceId, yyyymmdd) {
  const h = crypto.createHmac('sha256', Buffer.from(secret, 'utf8'))
    .update(`${deviceId}:${yyyymmdd}`, 'utf8').digest();
  const off = h[h.length - 1] & 0x0f;
  const bin = ((h[off] & 0x7f) << 24) | (h[off + 1] << 16) | (h[off + 2] << 8) | h[off + 3];
  return String(bin % 100000000).padStart(8, '0');
}

module.exports = async (req, res) => {
  // TODO: בדיקת הרשאת צוות תמיכה, למשל:
  if (req.headers['x-support-key'] !== process.env.SUPPORT_KEY) {
    return res.status(401).json({ error: 'unauthorized' });
  }
  const deviceId = String((req.query && req.query.deviceId) || '').trim();
  if (!/^[0-9a-fA-F]{8,32}$/.test(deviceId)) {
    return res.status(400).json({ error: 'deviceId לא תקין' });
  }
  const code = recoveryCode(process.env.RECOVERY_SECRET, deviceId, utcDate());
  res.status(200).json({ deviceId, code, validFor: 'היום (UTC), שימוש חד-פעמי' });
};

module.exports.recoveryCode = recoveryCode;
module.exports.utcDate = utcDate;
