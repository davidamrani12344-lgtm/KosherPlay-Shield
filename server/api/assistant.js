// ===== עוזר AI לבעלים – מגן כשר =====
// POST /api/assistant
// אבטחה:
//   1. הבקשה חתומה ע"י המכשיר (X-Device-Id + X-Signature, ראה device_signature.js).
//   2. רק מזהי מכשיר שברשימה ASSISTANT_DEVICE_IDS (משתנה סביבה, מופרד בפסיקים) מקבלים שירות.
//      → העוזר עובד רק בטלפון של הבעלים (דוד). כל מכשיר אחר מקבל 403.
//   3. העוזר לא מבצע כלום בעצמו: הוא מחזיר תשובה + "הצעות פעולה" מרשימה סגורה.
//      האפליקציה מציגה כל הצעה, ורק אחרי לחיצה של הבעלים על "אשר" היא מתבצעת.
//      (תואם את מדיניות Google Play: אין פעולות אוטונומיות דרך Accessibility.)
// משתני סביבה: DEVICE_API_KEY, ASSISTANT_DEVICE_IDS, ANTHROPIC_API_KEY, ASSISTANT_MODEL (אופציונלי)
//
// Body (מעבר לשדות החתימה הרגילים deviceId/timestamp):
//   { "messages": [{"role":"user"|"assistant","content":"..."}], "state": { ...מצב המכשיר... } }
// תשובה: { "success": true, "reply": "טקסט בעברית", "actions": [{ "type", "params", "label" }] }

const { verifyDeviceRequest } = require('../device_signature.js');

const TOOLS = [
  { name: 'set_app_allowed', description: 'להציע לאשר או לחסום אפליקציה לפי שם החבילה שלה (packageName מתוך state.apps).',
    input_schema: { type: 'object', properties: {
      packageName: { type: 'string' }, appName: { type: 'string' }, allowed: { type: 'boolean' } },
      required: ['packageName', 'allowed'] } },
  { name: 'set_feature', description: 'להציע להפעיל או לכבות תכונה מתקדמת.',
    input_schema: { type: 'object', properties: {
      feature: { type: 'string', enum: ['kosher_whatsapp', 'time_limits', 'unlock_request', 'tamper_alerts', 'kosher_browser', 'device_owner'] },
      on: { type: 'boolean' } }, required: ['feature', 'on'] } },
  { name: 'set_time_window', description: 'להציע שעות שימוש מותרות (פורמט HH:MM, 24 שעות). מחוץ להן פתוחים רק כלי בסיס.',
    input_schema: { type: 'object', properties: { start: { type: 'string' }, end: { type: 'string' } }, required: ['start', 'end'] } },
  { name: 'add_site', description: 'להציע להוסיף אתר (דומיין) לרשימת האתרים המאושרים בדפדפן הכשר.',
    input_schema: { type: 'object', properties: { domain: { type: 'string' } }, required: ['domain'] } },
  { name: 'remove_site', description: 'להציע להסיר אתר שהבעלים הוסיף לדפדפן הכשר.',
    input_schema: { type: 'object', properties: { domain: { type: 'string' } }, required: ['domain'] } },
  { name: 'set_protection', description: 'להציע להפעיל או לכבות את מצב ההגנה הראשי. לכבות רק אם הבעלים ביקש זאת במפורש.',
    input_schema: { type: 'object', properties: { on: { type: 'boolean' } }, required: ['on'] } },
];

const FEATURE_HE = { kosher_whatsapp: 'וואטסאפ כשר', time_limits: 'הגבלות זמן', unlock_request: 'בקשת פתיחת אפליקציה',
  tamper_alerts: 'התראות על ניסיונות עקיפה', kosher_browser: 'דפדפן כשר', device_owner: 'הגנת Device Owner' };

function label(name, p) {
  switch (name) {
    case 'set_app_allowed': return `${p.allowed ? 'לפתוח' : 'לחסום'} את ${p.appName || p.packageName}`;
    case 'set_feature': return `${p.on ? 'להפעיל' : 'לכבות'} ${FEATURE_HE[p.feature] || p.feature}`;
    case 'set_time_window': return `שעות שימוש מותרות: ${p.start}–${p.end}`;
    case 'add_site': return `להוסיף לדפדפן הכשר את ${p.domain}`;
    case 'remove_site': return `להסיר מהדפדפן הכשר את ${p.domain}`;
    case 'set_protection': return p.on ? 'להפעיל את מצב ההגנה' : '⚠️ לכבות את מצב ההגנה';
    default: return name;
  }
}

const SYSTEM = `אתה העוזר של בעל האפליקציה "מגן כשר" (סינון כשר לטלפון). אתה מדבר רק עם הבעלים, בעברית פשוטה וקצרה.
מה אתה עושה: עונה על שאלות על מצב הטלפון לפי state, מסביר למה דברים נחסמו, ומציע שינויים.
כללים:
- שינויים מציעים רק דרך הכלים. אתה לא מבצע כלום בעצמך – הבעלים יראה כל הצעה ויאשר או ידחה.
- לעולם אל תכתוב "עשיתי" או "שיניתי". כתוב "הכנתי הצעה, אשר אותה למטה".
- השתמש רק בשמות חבילה שמופיעים ב-state.apps. אם האפליקציה לא מופיעה, אמור שהיא לא מותקנת.
- אל תציע לכבות את ההגנה או להסיר Device Owner אלא אם הבעלים ביקש זאת במפורש.
- אם משהו לא ברור – שאל שאלה אחת קצרה.`;

function readRaw(req) {
  return new Promise((resolve, reject) => {
    if (req.rawBody) return resolve(Buffer.from(req.rawBody));
    const chunks = [];
    req.on('data', c => chunks.push(c));
    req.on('end', () => resolve(Buffer.concat(chunks)));
    req.on('error', reject);
  });
}

module.exports = async (req, res) => {
  if (req.method !== 'POST') return res.status(405).json({ success: false, error: 'POST only' });
  const raw = await readRaw(req);
  const v = verifyDeviceRequest(raw, req.headers);
  if (!v.ok) return res.status(401).json({ success: false, error: v.error });

  const allowed = String(process.env.ASSISTANT_DEVICE_IDS || '').split(',').map(s => s.trim().toLowerCase()).filter(Boolean);
  if (!allowed.includes(String(v.body.deviceId).toLowerCase())) {
    return res.status(403).json({ success: false, error: 'device_not_allowed' });
  }
  if (!process.env.ANTHROPIC_API_KEY) return res.status(500).json({ success: false, error: 'server_not_configured' });

  const messages = (Array.isArray(v.body.messages) ? v.body.messages : [])
    .slice(-12)
    .filter(m => (m.role === 'user' || m.role === 'assistant') && typeof m.content === 'string' && m.content.trim())
    .map(m => ({ role: m.role, content: m.content.slice(0, 4000) }));
  if (!messages.length || messages[messages.length - 1].role !== 'user') {
    return res.status(400).json({ success: false, error: 'no_user_message' });
  }
  const state = JSON.stringify(v.body.state || {}).slice(0, 60000);

  const r = await fetch('https://api.anthropic.com/v1/messages', {
    method: 'POST',
    headers: { 'content-type': 'application/json', 'x-api-key': process.env.ANTHROPIC_API_KEY, 'anthropic-version': '2023-06-01' },
    body: JSON.stringify({
      model: process.env.ASSISTANT_MODEL || 'claude-sonnet-5-5',
      max_tokens: 1024,
      system: SYSTEM + '\n\nמצב המכשיר כרגע (state):\n' + state,
      tools: TOOLS,
      messages,
    }),
  });
  if (!r.ok) return res.status(502).json({ success: false, error: 'ai_error_' + r.status });
  const data = await r.json();

  const reply = (data.content || []).filter(b => b.type === 'text').map(b => b.text).join('\n').trim();
  const actions = (data.content || []).filter(b => b.type === 'tool_use' && TOOLS.some(t => t.name === b.name))
    .slice(0, 10)
    .map(b => ({ type: b.name, params: b.input || {}, label: label(b.name, b.input || {}) }));

  return res.status(200).json({ success: true, reply: reply || (actions.length ? 'הכנתי הצעה – אשר אותה למטה.' : ''), actions });
};
