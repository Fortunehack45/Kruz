const DEV_LEAK_RE =
  /(rpc\s+\w+|pgrst|postgrest|supabase|paystack|railway|sqlstate|row[- ]level security|\brls\b|postgres|syntax error|null value in column|violates\s+\w+|relation\s+"|record\s+"|has no field|column\s+"|pl\/pgsql|cannot coerce|trigger\s+|function\s+public\.|stack\s*trace|oauth session verifier|\bpkce\b|env(?:ironment)?\s+var|service_role|monetization_config|http\s*[45]\d\d|\([45]\d\d\)|typeerror|referenceerror|failed to fetch|load failed|networkerror|\buuid\b)/i;

/**
 * Translates raw network, auth, or server errors into clear everyday language
 * for Kruz users without exposing developer or infrastructure details.
 */
export function friendlyError(
  err: unknown,
  fallback = 'Something went wrong. Please try again.',
): string {
  const raw =
    typeof err === 'string'
      ? err
      : err instanceof Error
        ? err.message
        : err && typeof err === 'object' && 'message' in err
          ? String((err as { message?: unknown }).message ?? '')
          : '';
  const msg = raw.trim();
  if (!msg) return fallback;
  const lower = msg.toLowerCase();

  if (
    lower.includes('failed to fetch') ||
    lower.includes('networkerror') ||
    lower.includes('load failed') ||
    lower.includes('err_internet') ||
    lower.includes('offline')
  ) {
    return 'Check your internet connection and try again.';
  }
  if (lower.includes('timed out') || lower.includes('timeout')) {
    return 'That took too long. Please try again.';
  }
  if (
    lower.includes('invalid login credentials') ||
    lower.includes('invalid_grant') ||
    lower.includes('wrong password')
  ) {
    return 'Incorrect email or password.';
  }
  if (lower.includes('email not confirmed')) {
    return 'Unable to sign in right now. Please try again or reset your password.';
  }
  if (
    lower.includes('user already registered') ||
    lower.includes('already exists') ||
    lower.includes('duplicate key') ||
    lower.includes('unique constraint')
  ) {
    return 'That account or username is already taken.';
  }
  if (lower.includes('rate limit') || lower.includes('too many requests') || lower.includes('429')) {
    return 'Too many attempts. Please wait a moment and try again.';
  }
  if (
    lower.includes('jwt') ||
    lower.includes('token is expired') ||
    lower.includes('session expired') ||
    lower.includes('not authenticated') ||
    lower.includes('authentication required')
  ) {
    return 'Your session expired. Please sign in again.';
  }
  if (lower.includes('permission denied') || lower.includes('forbidden')) {
    return "You don't have permission to do that.";
  }
  if (lower.includes('insufficient')) {
    return 'Your wallet balance is too low for this.';
  }
  if (lower.includes('invalid pin') || lower.includes('incorrect pin')) {
    return 'Incorrect wallet PIN. Please try again.';
  }
  if (lower.includes('dm_blocked')) {
    return "You can't message this account.";
  }
  if (lower.includes('dm_closed')) {
    return "This account isn't accepting new messages right now.";
  }
  if (lower.includes('dm_account_too_new')) {
    return 'This account only accepts messages from older accounts.';
  }
  if (lower.includes('dm_policy_following')) {
    return 'This person only accepts messages from people they follow.';
  }
  if (lower.includes('dm_policy_mutuals')) {
    return 'Only mutual followers can message this account.';
  }
  if (lower.includes('dm_policy_verified')) {
    return 'This person only accepts messages from verified accounts.';
  }
  if (lower.includes('dm_policy_campus')) {
    return 'This person only accepts messages from their campus.';
  }
  if (lower.includes('dm_policy_subscribers')) {
    return 'Only subscribers and people they follow can message this account.';
  }
  if (lower.includes('dm_request_media_disabled')) {
    return 'Wait for this person to accept your message request before sending media.';
  }
  if (lower.includes('account_unavailable')) {
    return "This account isn't available right now.";
  }
  if (msg.length > 160 || DEV_LEAK_RE.test(msg)) {
    return fallback;
  }
  return msg;
}

export function sanitizeToastMessage(msg: string): string {
  return friendlyError(msg, 'Something went wrong. Please try again.');
}
