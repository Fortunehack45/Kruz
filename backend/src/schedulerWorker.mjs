import { callSupabaseRpcService, hasServiceRoleKey } from './supabaseClient.mjs';

const SCHEDULER_TIMEOUT_MS = 8000;
const PUBLISH_INTERVAL_MS = 15_000;
const REMINDER_INTERVAL_MS = 300_000;

let publishRunning = false;
let reminderRunning = false;

export async function runScheduledPublishTick(limit = 50) {
  if (!hasServiceRoleKey()) return { ok: false, skipped: true };
  if (publishRunning) return { ok: true, skipped: true };
  publishRunning = true;
  try {
    return await callSupabaseRpcService(
      'publish_due_scheduled_posts',
      { p_limit: limit },
      { timeoutMs: SCHEDULER_TIMEOUT_MS },
    );
  } catch (err) {
    return { ok: false, error: err instanceof Error ? err.message : 'publish_due_scheduled_posts failed' };
  } finally {
    publishRunning = false;
  }
}

export async function runDraftRemindersTick(limit = 100) {
  if (!hasServiceRoleKey()) return { ok: false, skipped: true };
  if (reminderRunning) return { ok: true, skipped: true };
  reminderRunning = true;
  try {
    return await callSupabaseRpcService(
      'dispatch_due_draft_reminders',
      { p_limit: limit },
      { timeoutMs: SCHEDULER_TIMEOUT_MS },
    );
  } catch (err) {
    return { ok: false, error: err instanceof Error ? err.message : 'dispatch_due_draft_reminders failed' };
  } finally {
    reminderRunning = false;
  }
}

export function startSchedulerWorker() {
  if (process.env.KRUZ_ENABLE_SCHEDULER === 'false' || !hasServiceRoleKey()) {
    return { stop() {} };
  }

  const initialTimer = setTimeout(() => {
    void runScheduledPublishTick();
  }, 3000);
  if (typeof initialTimer.unref === 'function') initialTimer.unref();

  const publishTimer = setInterval(() => {
    void runScheduledPublishTick();
  }, PUBLISH_INTERVAL_MS);
  if (typeof publishTimer.unref === 'function') publishTimer.unref();

  const reminderTimer = setInterval(() => {
    void runDraftRemindersTick();
  }, REMINDER_INTERVAL_MS);
  if (typeof reminderTimer.unref === 'function') reminderTimer.unref();

  return {
    stop() {
      clearTimeout(initialTimer);
      clearInterval(publishTimer);
      clearInterval(reminderTimer);
    },
  };
}
