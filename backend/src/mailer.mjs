/**
 * Branded transactional email sender for Kruz (password recovery, security notices).
 * Uses Resend HTTP API when RESEND_API_KEY is configured in the environment.
 */

const RESEND_API_URL = 'https://api.resend.com/emails';

function escapeHtml(raw) {
  return String(raw || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

export function buildPasswordResetHtml({ resetUrl, handle }) {
  const safeUrl = escapeHtml(resetUrl);
  const greeting = handle ? `Hey @${escapeHtml(String(handle).replace(/^@/, ''))},` : 'Hey there,';
  return `<!doctype html>
<html lang="en">
<head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Reset your Kruz password</title></head>
<body style="margin:0;padding:24px;background:#0C0C0E;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;color:#F5F5F7;">
  <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:480px;margin:0 auto;background:#141418;border:1px solid rgba(255,255,255,0.08);border-radius:24px;overflow:hidden;">
    <tr>
      <td style="padding:28px 28px 20px;background:#FF4F04;color:#0C0C0E;">
        <div style="font-size:22px;font-weight:900;letter-spacing:-0.03em;">KRUZ</div>
        <div style="font-size:13px;font-weight:700;opacity:0.78;margin-top:2px;">Campus Social &amp; Live Audio</div>
      </td>
    </tr>
    <tr>
      <td style="padding:28px;">
        <h1 style="margin:0 0 12px;font-size:22px;font-weight:800;letter-spacing:-0.02em;color:#F5F5F7;">Reset your password</h1>
        <p style="margin:0 0 14px;font-size:15px;line-height:1.5;color:#C4C4CC;">${greeting}</p>
        <p style="margin:0 0 24px;font-size:15px;line-height:1.5;color:#C4C4CC;">Tap the button below to choose a new password for your Kruz account. This link expires shortly.</p>
        <a href="${safeUrl}" style="display:inline-block;padding:13px 26px;background:#FF4F04;color:#FFFFFF;text-decoration:none;font-size:15px;font-weight:800;border-radius:999px;">Reset Password</a>
        <p style="margin:24px 0 6px;font-size:12px;color:#8E8E98;">If the button doesn't work, paste this link into your browser:</p>
        <p style="margin:0;font-size:12px;word-break:break-all;color:#FF7A45;"><a href="${safeUrl}" style="color:#FF7A45;text-decoration:none;">${safeUrl}</a></p>
        <hr style="border:none;border-top:1px solid rgba(255,255,255,0.08);margin:24px 0 16px;">
        <p style="margin:0;font-size:12px;color:#8E8E98;">Didn't request this? You can safely ignore this email — your password won't change.</p>
      </td>
    </tr>
  </table>
</body>
</html>`;
}

export async function sendPasswordResetEmail({ to, resetUrl, handle = '' }) {
  const apiKey = String(process.env.RESEND_API_KEY || '').trim();
  if (!apiKey) {
    return { ok: false, unconfigured: true, error: 'RESEND_API_KEY is not configured' };
  }
  const from = String(process.env.MAIL_FROM || 'Kruz <noreply@kruzsocial.xyz>').trim();
  const res = await fetch(RESEND_API_URL, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${apiKey}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      from,
      to: [String(to).trim().toLowerCase()],
      subject: 'Reset your Kruz password',
      html: buildPasswordResetHtml({ resetUrl, handle }),
      text: `Reset your Kruz password using this link:\n${resetUrl}\n\nIf you didn't request this, you can safely ignore this message.`,
    }),
    signal: AbortSignal.timeout(10_000),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    return { ok: false, status: res.status, error: data?.message || data?.error || `Email send failed (${res.status})` };
  }
  return { ok: true, provider: 'resend', id: data?.id || null };
}
