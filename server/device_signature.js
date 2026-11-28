// ===== אימות בקשות מהמכשיר – מגן כשר =====
// כל בקשה מהאפליקציה (DeviceApi.java) נחתמת:
//   X-Signature = HMAC-SHA256(גוף הבקשה הגולמי, DEVICE_API_KEY) בקידוד hex (אותיות קטנות)
// חשוב: לחשב על הגוף הגולמי (raw body) לפני JSON.parse – אחרת החתימה לא תתאים.
// DEVICE_API_KEY – משתנה סביבה ב-Vercel. נפרד לגמרי מ-SUPPORT_KEY ומ-RECOVERY_SECRET.

const crypto = require('crypto');

const MAX_SKEW_SEC = 5 * 60; // מונע שליחה חוזרת של בקשה ישנה

function verifyDeviceRequest(rawBody, headers, now = Math.floor(Date.now() / 1000)) {
  const sig = String(headers['x-signature'] || '');
  const devId = String(headers['x-device-id'] || '');
  const expected = crypto.createHmac('sha256', process.env.DEVICE_API_KEY).update(rawBody).digest('hex');
  if (sig.length !== expected.length ||
      !crypto.timingSafeEqual(Buffer.from(sig), Buffer.from(expected))) {
    return { ok: false, error: 'bad_signature' };
  }
  let body;
  try { body = JSON.parse(rawBody.toString('utf8')); } catch (e) { return { ok: false, error: 'bad_json' }; }
  if (body.deviceId !== devId) return { ok: false, error: 'device_mismatch' };
  if (Math.abs(now - Number(body.timestamp)) > MAX_SKEW_SEC) return { ok: false, error: 'stale' };
  return { ok: true, body };
}

module.exports = { verifyDeviceRequest };
