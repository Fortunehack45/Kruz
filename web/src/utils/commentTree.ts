import type { PostReply, ReelComment, SquadComment } from '../types';

export interface ParentedNode<T> {
  parentId: string | null;
  item: T;
}

/**
 * Cycle-safe, orphan-safe tree assembler for Pulse replies using `parent_comment_id`.
 */
export function assemblePulseReplyTree(rows: ParentedNode<PostReply>[]): PostReply[] {
  if (!rows.length) return [];
  const byId = new Map<string, PostReply>();
  const childrenByParent = new Map<string, string[]>();
  const roots: string[] = [];

  for (const row of rows) {
    if (row.item.id) byId.set(row.item.id, row.item);
  }
  for (const row of rows) {
    const id = row.item.id;
    if (!id) continue;
    const pid = row.parentId?.trim() || null;
    if (!pid || pid === id || !byId.has(pid)) {
      roots.push(id);
    } else {
      const arr = childrenByParent.get(pid);
      if (arr) arr.push(id);
      else childrenByParent.set(pid, [id]);
    }
  }

  const visited = new Set<string>();
  const build = (id: string): PostReply | null => {
    if (visited.has(id)) return null;
    const base = byId.get(id);
    if (!base) return null;
    visited.add(id);
    const kids = (childrenByParent.get(id) || []).map(build).filter((x): x is PostReply => x !== null);
    return { ...base, replies: kids };
  };

  const out: PostReply[] = [];
  for (const rid of roots) {
    const node = build(rid);
    if (node) out.push(node);
  }
  for (const id of byId.keys()) {
    if (!visited.has(id)) {
      const node = build(id);
      if (node) out.push(node);
    }
  }
  return out;
}

/**
 * Cycle-safe, orphan-safe tree assembler for Squad comments using `parent_comment_id`.
 */
export function assembleSquadCommentTree(rows: ParentedNode<SquadComment>[]): SquadComment[] {
  if (!rows.length) return [];
  const byId = new Map<string, SquadComment>();
  const childrenByParent = new Map<string, string[]>();
  const roots: string[] = [];

  for (const row of rows) {
    if (row.item.id) byId.set(row.item.id, row.item);
  }
  for (const row of rows) {
    const id = row.item.id;
    if (!id) continue;
    const pid = row.parentId?.trim() || null;
    if (!pid || pid === id || !byId.has(pid)) {
      roots.push(id);
    } else {
      const arr = childrenByParent.get(pid);
      if (arr) arr.push(id);
      else childrenByParent.set(pid, [id]);
    }
  }

  const visited = new Set<string>();
  const build = (id: string): SquadComment | null => {
    if (visited.has(id)) return null;
    const base = byId.get(id);
    if (!base) return null;
    visited.add(id);
    const kids = (childrenByParent.get(id) || []).map(build).filter((x): x is SquadComment => x !== null);
    return { ...base, children: kids };
  };

  const out: SquadComment[] = [];
  for (const rid of roots) {
    const node = build(rid);
    if (node) out.push(node);
  }
  for (const id of byId.keys()) {
    if (!visited.has(id)) {
      const node = build(id);
      if (node) out.push(node);
    }
  }
  return out;
}

/**
 * 2-level TikTok-style assembler for Reel comments: walks up `parent_comment_id`
 * so replies-to-replies stay attached chronologically under their top-level root comment.
 */
export function assembleReelCommentTree(rows: ParentedNode<ReelComment>[]): ReelComment[] {
  if (!rows.length) return [];
  const byId = new Map<string, ReelComment>();
  const parentById = new Map<string, string | null>();

  for (const row of rows) {
    if (!row.item.id) continue;
    byId.set(row.item.id, row.item);
    parentById.set(row.item.id, row.parentId?.trim() || null);
  }

  const resolveRoot = (id: string): string => {
    let cur = id;
    const seen = new Set<string>();
    while (!seen.has(cur)) {
      seen.add(cur);
      const pid = parentById.get(cur) || null;
      if (!pid || pid === cur || !byId.has(pid)) return cur;
      cur = pid;
    }
    return cur;
  };

  const topIds: string[] = [];
  const repliesByRoot = new Map<string, Omit<ReelComment, 'replies'>[]>();
  for (const row of rows) {
    const id = row.item.id;
    if (!id) continue;
    const rootId = resolveRoot(id);
    if (rootId === id) {
      topIds.push(id);
    } else {
      const { replies: _ignored, ...flatReply } = row.item;
      const arr = repliesByRoot.get(rootId);
      if (arr) arr.push(flatReply);
      else repliesByRoot.set(rootId, [flatReply]);
    }
  }

  const out: ReelComment[] = [];
  for (const id of topIds) {
    const base = byId.get(id);
    if (base) out.push({ ...base, replies: repliesByRoot.get(id) || [] });
  }
  return out;
}

export function appendReelReplyTree(
  list: ReelComment[],
  parentId: string,
  entry: Omit<ReelComment, 'replies'>,
): ReelComment[] {
  return list.map((c) => {
    if (c.id === parentId || (c.replies || []).some((r) => r.id === parentId)) {
      return { ...c, replies: [...(c.replies || []), entry] };
    }
    return c;
  });
}

export function countPulseReplies(list: PostReply[]): number {
  return list.reduce((sum, item) => sum + 1 + countPulseReplies(item.replies || []), 0);
}

export function countSquadCommentsAll(list: SquadComment[]): number {
  return list.reduce((sum, item) => sum + 1 + countSquadCommentsAll(item.children || []), 0);
}

export function countReelCommentsAll(list: ReelComment[]): number {
  return list.reduce((sum, item) => sum + 1 + (item.replies?.length || 0), 0);
}

export function removePulseReplyTree(
  list: PostReply[],
  targetId: string,
): { next: PostReply[]; removed: number } {
  let removed = 0;
  const next: PostReply[] = [];
  for (const item of list) {
    if (item.id === targetId) {
      removed += 1 + countPulseReplies(item.replies || []);
    } else if (item.replies?.length) {
      const sub = removePulseReplyTree(item.replies, targetId);
      removed += sub.removed;
      next.push(sub.removed > 0 ? { ...item, replies: sub.next } : item);
    } else {
      next.push(item);
    }
  }
  return { next, removed };
}

export function removeSquadCommentTree(
  list: SquadComment[],
  targetId: string,
): { next: SquadComment[]; removed: number } {
  let removed = 0;
  const next: SquadComment[] = [];
  for (const item of list) {
    if (item.id === targetId) {
      removed += 1 + countSquadCommentsAll(item.children || []);
    } else if (item.children?.length) {
      const sub = removeSquadCommentTree(item.children, targetId);
      removed += sub.removed;
      next.push(sub.removed > 0 ? { ...item, children: sub.next } : item);
    } else {
      next.push(item);
    }
  }
  return { next, removed };
}

export function removeReelCommentTree(
  list: ReelComment[],
  targetId: string,
): { next: ReelComment[]; removed: number } {
  let removed = 0;
  const next: ReelComment[] = [];
  for (const item of list) {
    if (item.id === targetId) {
      removed += 1 + (item.replies?.length || 0);
    } else if (item.replies?.length) {
      const kept = item.replies.filter((rp) => rp.id !== targetId);
      if (kept.length !== item.replies.length) {
        removed += item.replies.length - kept.length;
        next.push({ ...item, replies: kept });
      } else {
        next.push(item);
      }
    } else {
      next.push(item);
    }
  }
  return { next, removed };
}
