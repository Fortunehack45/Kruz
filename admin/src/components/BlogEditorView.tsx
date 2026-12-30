import React, { useMemo, useRef, useState } from 'react';
import {
  ArrowLeft,
  Clock,
  Code,
  Copy,
  Desktop,
  DeviceMobile,
  Eye,
  FloppyDisk,
  Globe,
  Image as ImageIcon,
  LinkSimple,
  ListBullets,
  ListNumbers,
  MagnifyingGlass,
  Minus,
  PencilSimple,
  Plus,
  Quotes,
  Star,
  TextB,
  TextItalic,
  TextStrikethrough,
  TextUnderline,
  Trash,
  UploadSimple,
} from '@phosphor-icons/react';
import { adminFetch } from '../adminApi';
import { KruzActionMenu, KruzSelect } from './KruzDropdown';

export interface BlogPostRow {
  id: string;
  slug: string;
  title: string;
  short_card_title: string;
  category: 'Economy' | 'Product' | 'Safety' | 'Engineering' | string;
  category_pill_class: string;
  author_name: string;
  author_role?: string;
  read_time: string;
  visual_type: 'photo' | 'age-verification' | 'safeblur' | 'moderation' | string;
  cover_image_url?: string | null;
  excerpt: string;
  content_markdown: string;
  lead_paragraphs?: string[];
  sections?: { heading: string; paragraphs: string[]; widget?: string }[];
  tags: string[];
  meta_description: string;
  featured: boolean;
  status: 'draft' | 'published' | 'archived';
  published_at?: string | null;
  views_count?: number;
  updated_at?: string;
}

const CATEGORY_PILLS: Record<string, string> = {
  Economy: 'bg-[#FF9F0A] text-[#0C0C0E]',
  Product: 'bg-[#22C55E] text-[#0C0C0E]',
  Safety: 'bg-[#818CF8] text-[#0C0C0E]',
  Engineering: 'bg-[#FF5A36] text-[#0C0C0E]',
};

const CATEGORY_HEX: Record<string, string> = {
  Economy: '#FF9F0A',
  Product: '#22C55E',
  Safety: '#818CF8',
  Engineering: '#FF5A36',
};

function slugify(s: string): string {
  return String(s || '')
    .toLowerCase()
    .trim()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 72);
}

function estimateReadTime(md: string): string {
  const words = String(md || '').trim().split(/\s+/).filter(Boolean).length;
  const mins = Math.max(1, Math.round(words / 210));
  return `${mins} min read`;
}

function buildMarkdownFromLegacy(post: BlogPostRow): string {
  if (post.content_markdown && post.content_markdown.trim()) return post.content_markdown;
  const parts: string[] = [];
  if (Array.isArray(post.lead_paragraphs)) {
    for (const p of post.lead_paragraphs) {
      if (p) parts.push(p);
    }
  }
  if (Array.isArray(post.sections)) {
    for (const s of post.sections) {
      if (s?.heading) parts.push(`## ${s.heading}`);
      if (Array.isArray(s?.paragraphs)) {
        for (const p of s.paragraphs) {
          if (p) parts.push(p);
        }
      }
    }
  }
  return parts.join('\n\n');
}

function isSafePreviewUrl(raw: string): boolean {
  const s = raw.trim().toLowerCase();
  return s.startsWith('https://') || s.startsWith('http://') || s.startsWith('mailto:') || s.startsWith('/');
}

function renderInlinePreview(text: string, prefix: string): React.ReactNode[] {
  const nodes: React.ReactNode[] = [];
  const pattern = /(\*\*([^*]+)\*\*|__([^_]+)__|~~([^~]+)~~|\*([^*]+)\*|`([^`]+)`|!\[([^\]]*)\]\(([^)]+)\)|\[([^\]]+)\]\(([^)]+)\))/g;
  let last = 0;
  let m: RegExpExecArray | null;
  let i = 0;
  while ((m = pattern.exec(text)) !== null) {
    if (m.index > last) nodes.push(text.slice(last, m.index));
    const key = `${prefix}-${i++}`;
    if (m[2] !== undefined) nodes.push(<strong key={key}>{m[2]}</strong>);
    else if (m[3] !== undefined) nodes.push(<u key={key} style={{ textDecorationColor: '#FF5A36', textDecorationThickness: 2 }}>{m[3]}</u>);
    else if (m[4] !== undefined) nodes.push(<s key={key}>{m[4]}</s>);
    else if (m[5] !== undefined) nodes.push(<em key={key}>{m[5]}</em>);
    else if (m[6] !== undefined) nodes.push(<code key={key} className="pv-inline-code">{m[6]}</code>);
    else if (m[7] !== undefined && m[8] !== undefined && isSafePreviewUrl(m[8])) {
      nodes.push(<img key={key} src={m[8]} alt={m[7]} className="pv-img" />);
    } else if (m[9] !== undefined && m[10] !== undefined && isSafePreviewUrl(m[10])) {
      nodes.push(<a key={key} href={m[10]} target="_blank" rel="noreferrer" className="pv-link">{m[9]}</a>);
    }
    last = pattern.lastIndex;
  }
  if (last < text.length) nodes.push(text.slice(last));
  return nodes;
}

function LiveMarkdownPreview({ markdown }: { markdown: string }) {
  const lines = String(markdown || '').replace(/\r\n/g, '\n').split('\n');
  const blocks: React.ReactNode[] = [];
  let i = 0;
  while (i < lines.length) {
    const line = lines[i].trim();
    if (!line) { i += 1; continue; }
    if (line.startsWith('```')) {
      const code: string[] = [];
      i += 1;
      while (i < lines.length && !lines[i].trim().startsWith('```')) {
        code.push(lines[i]);
        i += 1;
      }
      i += 1;
      blocks.push(<pre key={`c-${i}`} className="pv-code">{code.join('\n')}</pre>);
      continue;
    }
    if (/^(---|\*\*\*|___)$/.test(line)) {
      blocks.push(<hr key={`hr-${i}`} className="pv-hr" />);
      i += 1; continue;
    }
    const imgMatch = line.match(/^!\[([^\]]*)\]\(([^)]+)\)$/);
    if (imgMatch && isSafePreviewUrl(imgMatch[2])) {
      blocks.push(
        <figure key={`img-${i}`} className="pv-fig">
          <img src={imgMatch[2]} alt={imgMatch[1]} className="pv-img" />
          {imgMatch[1] && <figcaption>{imgMatch[1]}</figcaption>}
        </figure>,
      );
      i += 1; continue;
    }
    if (line.startsWith('### ')) { blocks.push(<h4 key={`h3-${i}`} className="pv-h3">{renderInlinePreview(line.slice(4), `h3-${i}`)}</h4>); i += 1; continue; }
    if (line.startsWith('## ')) { blocks.push(<h3 key={`h2-${i}`} className="pv-h2">{renderInlinePreview(line.slice(3), `h2-${i}`)}</h3>); i += 1; continue; }
    if (line.startsWith('# ')) { blocks.push(<h2 key={`h1-${i}`} className="pv-h1">{renderInlinePreview(line.slice(2), `h1-${i}`)}</h2>); i += 1; continue; }
    if (line.startsWith('>')) {
      const qLines: string[] = [];
      while (i < lines.length && lines[i].trim().startsWith('>')) {
        qLines.push(lines[i].trim().replace(/^>\s?/, ''));
        i += 1;
      }
      blocks.push(<blockquote key={`bq-${i}`} className="pv-quote">{qLines.map((q, qi) => <p key={qi}>{renderInlinePreview(q, `bq-${i}-${qi}`)}</p>)}</blockquote>);
      continue;
    }
    if (/^[-*]\s+/.test(line)) {
      const items: string[] = [];
      while (i < lines.length && /^[-*]\s+/.test(lines[i].trim())) {
        items.push(lines[i].trim().replace(/^[-*]\s+/, ''));
        i += 1;
      }
      blocks.push(<ul key={`ul-${i}`} className="pv-ul">{items.map((it, idx) => <li key={idx}>{renderInlinePreview(it, `ul-${i}-${idx}`)}</li>)}</ul>);
      continue;
    }
    if (/^\d+\.\s+/.test(line)) {
      const items: string[] = [];
      while (i < lines.length && /^\d+\.\s+/.test(lines[i].trim())) {
        items.push(lines[i].trim().replace(/^\d+\.\s+/, ''));
        i += 1;
      }
      blocks.push(<ol key={`ol-${i}`} className="pv-ol">{items.map((it, idx) => <li key={idx}>{renderInlinePreview(it, `ol-${i}-${idx}`)}</li>)}</ol>);
      continue;
    }
    const pLines: string[] = [];
    while (i < lines.length && lines[i].trim() && !/^(#{1,3}\s|>|[-*]\s|\d+\.\s|```|---|\*\*\*|___)/.test(lines[i].trim()) && !/^!\[([^\]]*)\]\(([^)]+)\)$/.test(lines[i].trim())) {
      pLines.push(lines[i].trim());
      i += 1;
    }
    blocks.push(<p key={`p-${i}`} className="pv-p">{renderInlinePreview(pLines.join(' '), `p-${i}`)}</p>);
  }
  return <div className="pv-body">{blocks.length ? blocks : <p className="pv-placeholder">Start writing to see your article live...</p>}</div>;
}

function emptyDraft(): BlogPostRow {
  return {
    id: '',
    slug: '',
    title: '',
    short_card_title: '',
    category: 'Product',
    category_pill_class: CATEGORY_PILLS.Product,
    author_name: 'Kruz Product Team',
    author_role: 'Editorial',
    read_time: '3 min read',
    visual_type: 'photo',
    cover_image_url: '',
    excerpt: '',
    content_markdown: '',
    tags: [],
    meta_description: '',
    featured: false,
    status: 'draft',
  };
}

export function BlogEditorView({
  posts,
  onRefresh,
  onToast,
}: {
  posts: BlogPostRow[];
  onRefresh: () => void;
  onToast: (msg: string) => void;
}) {
  const [editing, setEditing] = useState<BlogPostRow | null>(null);
  const [slugLocked, setSlugLocked] = useState(false);
  const [tagsText, setTagsText] = useState('');
  const [searchQ, setSearchQ] = useState('');
  const [statusFilter, setStatusFilter] = useState('all');
  const [catFilter, setCatFilter] = useState('all');
  const [layoutMode, setLayoutMode] = useState<'split' | 'edit' | 'preview'>('split');
  const [previewKind, setPreviewKind] = useState<'article' | 'card'>('article');
  const [previewDevice, setPreviewDevice] = useState<'desktop' | 'mobile'>('desktop');
  const [headingPick, setHeadingPick] = useState('p');
  const [saving, setSaving] = useState(false);
  const [uploading, setUploading] = useState(false);

  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const coverInputRef = useRef<HTMLInputElement>(null);
  const inlineImgRef = useRef<HTMLInputElement>(null);

  const stats = useMemo(() => ({
    published: posts.filter((p) => p.status === 'published').length,
    drafts: posts.filter((p) => p.status === 'draft').length,
    featured: posts.filter((p) => p.featured).length,
    views: posts.reduce((acc, p) => acc + Number(p.views_count || 0), 0),
  }), [posts]);

  const filteredPosts = useMemo(() => {
    const q = searchQ.trim().toLowerCase();
    return posts.filter((p) => {
      if (statusFilter !== 'all' && p.status !== statusFilter) return false;
      if (catFilter !== 'all' && p.category !== catFilter) return false;
      if (q && !`${p.title} ${p.slug} ${p.author_name} ${p.category}`.toLowerCase().includes(q)) return false;
      return true;
    });
  }, [posts, searchQ, statusFilter, catFilter]);

  const startNew = () => {
    const d = emptyDraft();
    setEditing(d);
    setTagsText('');
    setSlugLocked(false);
    setLayoutMode('split');
  };

  const startEdit = (post: BlogPostRow) => {
    const md = buildMarkdownFromLegacy(post);
    setEditing({ ...post, content_markdown: md });
    setTagsText(Array.isArray(post.tags) ? post.tags.join(', ') : '');
    setSlugLocked(true);
    setLayoutMode('split');
  };

  const duplicatePost = (post: BlogPostRow) => {
    const md = buildMarkdownFromLegacy(post);
    setEditing({
      ...post,
      id: '',
      title: `${post.title} (Copy)`,
      slug: `${post.slug}-copy`,
      status: 'draft',
      featured: false,
      content_markdown: md,
    });
    setTagsText(Array.isArray(post.tags) ? post.tags.join(', ') : '');
    setSlugLocked(false);
    onToast('Loaded duplicate draft');
  };

  const savePost = async (nextStatus?: 'draft' | 'published' | 'archived') => {
    if (!editing) return;
    if (!editing.title.trim()) {
      onToast('Article title is required');
      return;
    }
    const status = nextStatus ?? editing.status;
    setSaving(true);
    const res = await adminFetch('/v1/admin/blog', {
      method: 'POST',
      body: JSON.stringify({
        id: editing.id || null,
        slug: editing.slug.trim() || slugify(editing.title),
        title: editing.title.trim(),
        short_card_title: editing.short_card_title.trim() || editing.title.trim().slice(0, 72),
        category: editing.category,
        category_pill_class: CATEGORY_PILLS[editing.category] || CATEGORY_PILLS.Product,
        author_name: editing.author_name.trim() || 'Kruz Product Team',
        author_role: editing.author_role || 'Editorial',
        read_time: editing.read_time.trim() || estimateReadTime(editing.content_markdown),
        visual_type: editing.visual_type,
        cover_image_url: editing.cover_image_url?.trim() || null,
        excerpt: editing.excerpt.trim(),
        content_markdown: editing.content_markdown,
        lead_paragraphs: editing.lead_paragraphs || [],
        sections: editing.sections || [],
        tags: tagsText.split(',').map((t) => t.trim()).filter(Boolean),
        meta_description: editing.meta_description.trim(),
        featured: editing.featured,
        status,
      }),
    });
    setSaving(false);
    if (!res.ok || res.data?.ok === false) {
      onToast((res.ok ? res.data?.error : res.error) || 'Could not save article');
      return;
    }
    const savedPost = res.data?.post as BlogPostRow | undefined;
    if (savedPost) {
      setEditing({ ...savedPost, content_markdown: savedPost.content_markdown || editing.content_markdown });
      setSlugLocked(true);
    }
    onToast(status === 'published' ? 'Article published live!' : 'Draft saved');
    onRefresh();
  };

  const quickToggleStatus = async (post: BlogPostRow) => {
    const next = post.status === 'published' ? 'draft' : 'published';
    const res = await adminFetch('/v1/admin/blog', {
      method: 'POST',
      body: JSON.stringify({
        ...post,
        status: next,
        content_markdown: post.content_markdown || '',
      }),
    });
    if (!res.ok || res.data?.ok === false) {
      onToast((res.ok ? res.data?.error : res.error) || 'Could not update status');
      return;
    }
    onToast(next === 'published' ? 'Published to website' : 'Moved to drafts');
    onRefresh();
  };

  const deletePost = async (post: BlogPostRow) => {
    if (!window.confirm(`Delete "${post.title}" permanently?`)) return;
    const res = await adminFetch(`/v1/admin/blog?id=${encodeURIComponent(post.id)}`, { method: 'DELETE' });
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    if (editing?.id === post.id) setEditing(null);
    onToast('Article deleted');
    onRefresh();
  };

  const wrapSelection = (before: string, after = before, placeholder = 'text') => {
    const ta = textareaRef.current;
    if (!ta || !editing) return;
    const start = ta.selectionStart ?? 0;
    const end = ta.selectionEnd ?? 0;
    const current = editing.content_markdown;
    const selected = current.slice(start, end) || placeholder;
    const next = current.slice(0, start) + before + selected + after + current.slice(end);
    setEditing({ ...editing, content_markdown: next, read_time: estimateReadTime(next) });
    window.setTimeout(() => {
      ta.focus();
      ta.setSelectionRange(start + before.length, start + before.length + selected.length);
    }, 10);
  };

  const insertLinePrefix = (prefix: string) => {
    const ta = textareaRef.current;
    if (!ta || !editing) return;
    const start = ta.selectionStart ?? 0;
    const current = editing.content_markdown;
    const lineStart = current.lastIndexOf('\n', Math.max(0, start - 1)) + 1;
    const next = current.slice(0, lineStart) + prefix + current.slice(lineStart);
    setEditing({ ...editing, content_markdown: next });
    window.setTimeout(() => ta.focus(), 10);
  };

  const uploadImageFile = async (file: File, target: 'cover' | 'inline') => {
    if (file.size > 5 * 1024 * 1024) {
      onToast('Image must be 5 MB or smaller');
      return;
    }
    setUploading(true);
    try {
      const dataUrl = await new Promise<string>((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(String(reader.result || ''));
        reader.onerror = () => reject(new Error('Could not read file'));
        reader.readAsDataURL(file);
      });
      const res = await adminFetch<{ ok: boolean; url?: string; error?: string }>('/v1/admin/blog/upload-image', {
        method: 'POST',
        body: JSON.stringify({ dataUrl, filename: file.name, contentType: file.type }),
      });
      if (!res.ok || !res.data?.url) {
        onToast((res.ok ? res.data?.error : res.error) || 'Upload failed');
        return;
      }
      const url = res.data.url;
      if (target === 'cover' && editing) {
        setEditing({ ...editing, cover_image_url: url, visual_type: 'photo' });
      } else if (target === 'inline' && editing) {
        wrapSelection(`\n![${file.name.replace(/\.[^.]+$/, '')}](${url})\n`, '', '');
      }
      onToast('Image uploaded');
    } catch {
      onToast('Image upload failed');
    } finally {
      setUploading(false);
    }
  };

  if (editing) {
    const wordCount = editing.content_markdown.trim() ? editing.content_markdown.trim().split(/\s+/).length : 0;
    const pillColor = CATEGORY_HEX[editing.category] || '#22C55E';

    return (
      <div className="dash-stack">
        {/* Sticky editor bar */}
        <div className="obs-card editor-topbar">
          <div className="editor-topbar-left">
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => setEditing(null)}>
              <ArrowLeft size={14} weight="bold" /> Articles
            </button>
            <span className={editing.status === 'published' ? 'pill pill-green' : editing.status === 'archived' ? 'pill pill-muted' : 'pill pill-orange'}>
              {editing.status}
            </span>
            <span className="editor-meta-mini">{wordCount} words · {editing.read_time}</span>
          </div>

          <div className="editor-topbar-right">
            <div className="seg-group">
              {(['edit', 'split', 'preview'] as const).map((m) => (
                <button
                  key={m}
                  type="button"
                  onClick={() => setLayoutMode(m)}
                  className={`seg-btn ${layoutMode === m ? 'is-active' : ''}`}
                >
                  {m === 'edit' ? 'Write' : m === 'split' ? 'Split' : 'Preview'}
                </button>
              ))}
            </div>
            <button type="button" className="btn btn-ghost btn-sm" disabled={saving} onClick={() => void savePost('draft')}>
              <FloppyDisk size={14} /> {saving ? 'Saving...' : 'Save Draft'}
            </button>
            <button type="button" className="btn btn-primary btn-sm" disabled={saving} onClick={() => void savePost('published')}>
              <Globe size={14} weight="bold" /> {editing.status === 'published' ? 'Update Live' : 'Publish'}
            </button>
          </div>
        </div>

        {/* Split Editor + Live Preview */}
        <div className={`editor-shell mode-${layoutMode}`}>
          {layoutMode !== 'preview' && (
            <div className="obs-card editor-pane">
              <div className="field">
                <label>Article Title</label>
                <input
                  className="input editor-title-input"
                  value={editing.title}
                  onChange={(e) => {
                    const title = e.target.value;
                    setEditing({
                      ...editing,
                      title,
                      slug: slugLocked ? editing.slug : slugify(title),
                      short_card_title: editing.short_card_title || title.slice(0, 72),
                    });
                  }}
                  placeholder="Write a clear, memorable headline..."
                />
              </div>

              <div className="editor-meta-grid">
                <div className="field">
                  <label>URL Slug</label>
                  <input
                    className="input"
                    value={editing.slug}
                    onChange={(e) => {
                      setSlugLocked(true);
                      setEditing({ ...editing, slug: slugify(e.target.value) });
                    }}
                    placeholder="article-url-slug"
                  />
                </div>
                <div className="field">
                  <label>Card Title ({editing.short_card_title.length}/72)</label>
                  <input
                    className="input"
                    maxLength={72}
                    value={editing.short_card_title}
                    onChange={(e) => setEditing({ ...editing, short_card_title: e.target.value })}
                    placeholder="Short card headline"
                  />
                </div>
              </div>

              <div className="editor-meta-grid-3">
                <div className="field">
                  <label>Category</label>
                  <KruzSelect
                    value={editing.category}
                    onChange={(v) => setEditing({ ...editing, category: v, category_pill_class: CATEGORY_PILLS[v] || CATEGORY_PILLS.Product })}
                    options={[
                      { value: 'Economy', label: 'Economy', dotColor: '#FF9F0A' },
                      { value: 'Product', label: 'Product', dotColor: '#22C55E' },
                      { value: 'Safety', label: 'Safety', dotColor: '#818CF8' },
                      { value: 'Engineering', label: 'Engineering', dotColor: '#FF5A36' },
                    ]}
                  />
                </div>
                <div className="field">
                  <label>Visual Style</label>
                  <KruzSelect
                    value={editing.visual_type}
                    onChange={(v) => setEditing({ ...editing, visual_type: v })}
                    options={[
                      { value: 'photo', label: 'Photo Cover' },
                      { value: 'age-verification', label: 'Live Space Graphic' },
                      { value: 'safeblur', label: 'Privacy Shield Graphic' },
                      { value: 'moderation', label: 'Kruz Emblem Graphic' },
                    ]}
                  />
                </div>
                <div className="field">
                  <label>Status</label>
                  <KruzSelect
                    value={editing.status}
                    onChange={(v) => setEditing({ ...editing, status: v as BlogPostRow['status'] })}
                    options={[
                      { value: 'draft', label: 'Draft', dotColor: '#FF4F04' },
                      { value: 'published', label: 'Published', dotColor: '#34d399' },
                      { value: 'archived', label: 'Archived', dotColor: '#71717a' },
                    ]}
                  />
                </div>
              </div>

              <div className="editor-meta-grid">
                <div className="field">
                  <label>Author</label>
                  <input className="input" value={editing.author_name} onChange={(e) => setEditing({ ...editing, author_name: e.target.value })} />
                </div>
                <div className="field">
                  <label>Read Time</label>
                  <input className="input" value={editing.read_time} onChange={(e) => setEditing({ ...editing, read_time: e.target.value })} placeholder="4 min read" />
                </div>
              </div>

              <div className="field">
                <label>Cover Image URL (or upload)</label>
                <div style={{ display: 'flex', gap: 8 }}>
                  <input
                    className="input"
                    value={editing.cover_image_url || ''}
                    onChange={(e) => setEditing({ ...editing, cover_image_url: e.target.value })}
                    placeholder="https://..."
                  />
                  <input
                    ref={coverInputRef}
                    type="file"
                    accept="image/png,image/jpeg,image/webp,image/gif"
                    style={{ display: 'none' }}
                    onChange={(e) => {
                      const file = e.target.files?.[0];
                      if (file) void uploadImageFile(file, 'cover');
                      e.target.value = '';
                    }}
                  />
                  <button
                    type="button"
                    className="btn btn-ghost btn-sm"
                    disabled={uploading}
                    onClick={() => coverInputRef.current?.click()}
                    style={{ height: 40, flexShrink: 0 }}
                  >
                    <UploadSimple size={14} weight="bold" /> {uploading ? 'Uploading...' : 'Upload'}
                  </button>
                </div>
              </div>

              <div className="field">
                <label>Excerpt (shown on blog grid &amp; cards)</label>
                <textarea
                  className="textarea"
                  rows={2}
                  value={editing.excerpt}
                  onChange={(e) => setEditing({ ...editing, excerpt: e.target.value })}
                  placeholder="One or two sentences summarizing this post..."
                />
              </div>

              {/* Formatting toolbar */}
              <div className="md-toolbar">
                <KruzSelect
                  compact
                  value={headingPick}
                  ariaLabel="Text style"
                  onChange={(v) => {
                    setHeadingPick(v);
                    if (v === 'h2') insertLinePrefix('## ');
                    else if (v === 'h3') insertLinePrefix('### ');
                    else if (v === 'callout') insertLinePrefix('> [!NOTE] ');
                  }}
                  options={[
                    { value: 'p', label: 'Paragraph' },
                    { value: 'h2', label: 'Heading 2' },
                    { value: 'h3', label: 'Heading 3' },
                    { value: 'callout', label: 'Callout Box' },
                  ]}
                />
                <span className="md-sep" />
                <button type="button" className="md-btn" title="Bold (Ctrl+B)" onClick={() => wrapSelection('**', '**', 'bold text')}><TextB size={15} weight="bold" /></button>
                <button type="button" className="md-btn" title="Italic (Ctrl+I)" onClick={() => wrapSelection('*', '*', 'italic text')}><TextItalic size={15} /></button>
                <button type="button" className="md-btn" title="Underline" onClick={() => wrapSelection('__', '__', 'underlined')}><TextUnderline size={15} /></button>
                <button type="button" className="md-btn" title="Strikethrough" onClick={() => wrapSelection('~~', '~~', 'strike')}><TextStrikethrough size={15} /></button>
                <span className="md-sep" />
                <button type="button" className="md-btn" title="Link" onClick={() => wrapSelection('[', '](https://kruzsocial.xyz)', 'link text')}><LinkSimple size={15} /></button>
                <button type="button" className="md-btn" title="Blockquote" onClick={() => insertLinePrefix('> ')}><Quotes size={15} /></button>
                <button type="button" className="md-btn" title="Bullet list" onClick={() => insertLinePrefix('- ')}><ListBullets size={15} /></button>
                <button type="button" className="md-btn" title="Numbered list" onClick={() => insertLinePrefix('1. ')}><ListNumbers size={15} /></button>
                <button type="button" className="md-btn" title="Code block" onClick={() => wrapSelection('\n```\n', '\n```\n', 'code snippet')}><Code size={15} /></button>
                <button type="button" className="md-btn" title="Divider" onClick={() => wrapSelection('\n---\n', '', '')}><Minus size={15} /></button>
                <button type="button" className="md-btn" title="Insert image" onClick={() => inlineImgRef.current?.click()}><ImageIcon size={15} /></button>
                <input
                  ref={inlineImgRef}
                  type="file"
                  accept="image/png,image/jpeg,image/webp,image/gif"
                  style={{ display: 'none' }}
                  onChange={(e) => {
                    const file = e.target.files?.[0];
                    if (file) void uploadImageFile(file, 'inline');
                    e.target.value = '';
                  }}
                />
              </div>

              <textarea
                ref={textareaRef}
                className="textarea md-textarea"
                rows={16}
                value={editing.content_markdown}
                onChange={(e) => {
                  const md = e.target.value;
                  setEditing({ ...editing, content_markdown: md, read_time: estimateReadTime(md) });
                }}
                onKeyDown={(e) => {
                  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
                    e.preventDefault();
                    void savePost();
                  } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'b') {
                    e.preventDefault();
                    wrapSelection('**', '**', 'bold text');
                  } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'i') {
                    e.preventDefault();
                    wrapSelection('*', '*', 'italic text');
                  }
                }}
                placeholder="Write your article in Markdown... Use ## for headings, > for quotes, ![alt](url) for images."
              />

              <div className="editor-meta-grid">
                <div className="field">
                  <label>Tags (comma separated)</label>
                  <input className="input" value={tagsText} onChange={(e) => setTagsText(e.target.value)} placeholder="spaces, campus, creators" />
                </div>
                <div className="field" style={{ justifyContent: 'flex-end' }}>
                  <div className="toggle-row" style={{ padding: '6px 0', borderBottom: 'none' }}>
                    <div>
                      <div style={{ fontSize: 13, fontWeight: 600 }}>Featured article</div>
                      <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>Pins to hero slot on blog</div>
                    </div>
                    <button
                      type="button"
                      className={`switch ${editing.featured ? 'on' : ''}`}
                      onClick={() => setEditing({ ...editing, featured: !editing.featured })}
                    >
                      <span className="switch-knob" />
                    </button>
                  </div>
                </div>
              </div>

              <div className="field">
                <label>SEO Meta Description ({editing.meta_description.length}/160)</label>
                <input
                  className="input"
                  maxLength={160}
                  value={editing.meta_description}
                  onChange={(e) => setEditing({ ...editing, meta_description: e.target.value })}
                  placeholder="Optional search engine description..."
                />
              </div>
            </div>
          )}

          {layoutMode !== 'edit' && (
            <div className="obs-card preview-pane">
              <div className="preview-toolbar">
                <div className="seg-group">
                  <button type="button" className={`seg-btn ${previewKind === 'article' ? 'is-active' : ''}`} onClick={() => setPreviewKind('article')}>
                    Article
                  </button>
                  <button type="button" className={`seg-btn ${previewKind === 'card' ? 'is-active' : ''}`} onClick={() => setPreviewKind('card')}>
                    Home Card
                  </button>
                </div>
                {previewKind === 'article' && (
                  <div className="seg-group">
                    <button type="button" className={`seg-btn ${previewDevice === 'desktop' ? 'is-active' : ''}`} onClick={() => setPreviewDevice('desktop')}>
                      <Desktop size={13} />
                    </button>
                    <button type="button" className={`seg-btn ${previewDevice === 'mobile' ? 'is-active' : ''}`} onClick={() => setPreviewDevice('mobile')}>
                      <DeviceMobile size={13} />
                    </button>
                  </div>
                )}
              </div>

              <div className="preview-stage">
                {previewKind === 'card' ? (
                  <div className="pv-home-card">
                    {editing.cover_image_url ? (
                      <img src={editing.cover_image_url} alt="" className="pv-home-card-img" />
                    ) : (
                      <div className="pv-home-card-bg" />
                    )}
                    <div className="pv-home-card-scrim" />
                    <span className="pv-home-card-pill">{editing.category}</span>
                    <div className="pv-home-card-bottom">
                      <h3>{editing.short_card_title || editing.title || 'Your article card headline'}</h3>
                      <div className="pv-home-card-meta"><Clock size={12} /> {editing.read_time}</div>
                    </div>
                  </div>
                ) : (
                  <div className={`pv-article-frame ${previewDevice === 'mobile' ? 'is-mobile' : ''}`}>
                    <div className="pv-article-hero">
                      <span className="pv-article-cat" style={{ background: pillColor }}>
                        {editing.category}
                      </span>
                      <h1>{editing.title || 'Untitled Kruz Article'}</h1>
                      <p>{editing.read_time} · Written by {editing.author_name || 'Kruz Product Team'}</p>
                    </div>
                    {editing.cover_image_url && (
                      <div className="pv-article-cover-wrap">
                        <img src={editing.cover_image_url} alt="" className="pv-article-cover" />
                      </div>
                    )}
                    <div className="pv-article-content">
                      {editing.excerpt && <p className="pv-excerpt">{editing.excerpt}</p>}
                      <LiveMarkdownPreview markdown={editing.content_markdown} />
                    </div>
                  </div>
                )}
              </div>
            </div>
          )}
        </div>
      </div>
    );
  }

  return (
    <div className="dash-stack">
      <div className="kpi-grid-obs">
        <div className="obs-card kpi-obs">
          <div className="kpi-obs-top"><span className="kpi-obs-label">Published</span><span className="delta-pill is-up">Live</span></div>
          <div className="kpi-obs-row"><span className="kpi-obs-value">{stats.published}</span></div>
        </div>
        <div className="obs-card kpi-obs">
          <div className="kpi-obs-top"><span className="kpi-obs-label">Drafts</span><span className="delta-pill is-brand">WIP</span></div>
          <div className="kpi-obs-row"><span className="kpi-obs-value">{stats.drafts}</span></div>
        </div>
        <div className="obs-card kpi-obs">
          <div className="kpi-obs-top"><span className="kpi-obs-label">Featured</span></div>
          <div className="kpi-obs-row"><span className="kpi-obs-value">{stats.featured}</span></div>
        </div>
        <div className="obs-card kpi-obs">
          <div className="kpi-obs-top"><span className="kpi-obs-label">Total Article Views</span></div>
          <div className="kpi-obs-row"><span className="kpi-obs-value">{stats.views.toLocaleString()}</span></div>
        </div>
      </div>

      <div className="obs-card">
        <div className="toolbar" style={{ marginBottom: 14, justifyContent: 'space-between' }}>
          <div className="toolbar" style={{ flex: 1 }}>
            <div className="search-input-wrap" style={{ flex: 1, maxWidth: 280 }}>
              <MagnifyingGlass size={14} className="search-input-icon" />
              <input
                className="input search-input-pad"
                placeholder="Search articles..."
                value={searchQ}
                onChange={(e) => setSearchQ(e.target.value)}
              />
            </div>
            <KruzSelect
              value={statusFilter}
              onChange={setStatusFilter}
              ariaLabel="Filter status"
              options={[
                { value: 'all', label: 'All statuses' },
                { value: 'published', label: 'Published', dotColor: '#34d399' },
                { value: 'draft', label: 'Draft', dotColor: '#FF4F04' },
                { value: 'archived', label: 'Archived', dotColor: '#71717a' },
              ]}
            />
            <KruzSelect
              value={catFilter}
              onChange={setCatFilter}
              ariaLabel="Filter category"
              options={[
                { value: 'all', label: 'All categories' },
                { value: 'Economy', label: 'Economy', dotColor: '#FF9F0A' },
                { value: 'Product', label: 'Product', dotColor: '#22C55E' },
                { value: 'Safety', label: 'Safety', dotColor: '#818CF8' },
                { value: 'Engineering', label: 'Engineering', dotColor: '#FF5A36' },
              ]}
            />
          </div>
          <button type="button" className="btn btn-primary btn-sm" onClick={startNew}>
            <Plus size={14} weight="bold" /> New Article
          </button>
        </div>

        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Article</th>
                <th>Category</th>
                <th>Author</th>
                <th>Status</th>
                <th>Views</th>
                <th>Updated</th>
                <th style={{ textAlign: 'right' }}>Actions</th>
              </tr>
            </thead>
            <tbody>
              {filteredPosts.length === 0 ? (
                <tr>
                  <td colSpan={7} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 32 }}>
                    No matching blog articles. Click <strong>New Article</strong> to write one.
                  </td>
                </tr>
              ) : (
                filteredPosts.map((p) => (
                  <tr key={p.id} style={{ cursor: 'pointer' }} onClick={() => startEdit(p)}>
                    <td>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                        {p.featured && <Star size={14} weight="fill" color="#FF4F04" />}
                        <div>
                          <strong>{p.title}</strong>
                          <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>/{p.slug}</div>
                        </div>
                      </div>
                    </td>
                    <td>
                      <span className="pill pill-muted" style={{ color: CATEGORY_HEX[p.category] || '#e4e4e7' }}>
                        {p.category}
                      </span>
                    </td>
                    <td style={{ fontSize: 12.5 }}>{p.author_name}</td>
                    <td>
                      <span className={p.status === 'published' ? 'pill pill-green' : p.status === 'archived' ? 'pill pill-muted' : 'pill pill-orange'}>
                        {p.status}
                      </span>
                    </td>
                    <td style={{ fontVariantNumeric: 'tabular-nums' }}>{Number(p.views_count || 0)}</td>
                    <td style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap' }}>
                      {String(p.updated_at || p.published_at || '').slice(0, 10)}
                    </td>
                    <td style={{ textAlign: 'right' }} onClick={(e) => e.stopPropagation()}>
                      <KruzActionMenu
                        ariaLabel={`Actions for ${p.title}`}
                        items={[
                          { label: 'Edit Article', icon: <PencilSimple size={14} />, onClick: () => startEdit(p) },
                          { label: p.status === 'published' ? 'Move to Drafts' : 'Publish Live', icon: <Eye size={14} />, onClick: () => void quickToggleStatus(p) },
                          { label: 'Duplicate', icon: <Copy size={14} />, onClick: () => duplicatePost(p) },
                          { label: 'Delete Article', icon: <Trash size={14} />, danger: true, onClick: () => void deletePost(p) },
                        ]}
                      />
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
