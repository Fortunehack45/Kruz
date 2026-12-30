import React from 'react';

function isSafeHref(raw: string): boolean {
  const s = raw.trim().toLowerCase();
  return s.startsWith('https://') || s.startsWith('http://') || s.startsWith('mailto:') || s.startsWith('/');
}

function renderInline(text: string, keyPrefix: string): React.ReactNode[] {
  const nodes: React.ReactNode[] = [];
  const pattern = /(\*\*([^*]+)\*\*|__([^_]+)__|~~([^~]+)~~|\*([^*]+)\*|`([^`]+)`|!\[([^\]]*)\]\(([^)]+)\)|\[([^\]]+)\]\(([^)]+)\))/g;
  let lastIndex = 0;
  let match: RegExpExecArray | null;
  let idx = 0;

  while ((match = pattern.exec(text)) !== null) {
    if (match.index > lastIndex) {
      nodes.push(text.slice(lastIndex, match.index));
    }
    const key = `${keyPrefix}-${idx++}`;
    if (match[2] !== undefined) {
      nodes.push(<strong key={key} className="font-bold text-[#0C0C0E]">{match[2]}</strong>);
    } else if (match[3] !== undefined) {
      nodes.push(<u key={key} className="underline decoration-[#FF5A36] decoration-2 underline-offset-2">{match[3]}</u>);
    } else if (match[4] !== undefined) {
      nodes.push(<s key={key} className="line-through text-zinc-500">{match[4]}</s>);
    } else if (match[5] !== undefined) {
      nodes.push(<em key={key} className="italic">{match[5]}</em>);
    } else if (match[6] !== undefined) {
      nodes.push(
        <code key={key} className="px-1.5 py-0.5 rounded-md bg-zinc-100 text-[#0C0C0E] font-mono text-[0.9em]">
          {match[6]}
        </code>,
      );
    } else if (match[7] !== undefined && match[8] !== undefined) {
      if (isSafeHref(match[8])) {
        nodes.push(
          <img
            key={key}
            src={match[8]}
            alt={match[7]}
            className="my-4 w-full rounded-[20px] object-cover max-h-[420px] shadow-md"
          />,
        );
      }
    } else if (match[9] !== undefined && match[10] !== undefined) {
      if (isSafeHref(match[10])) {
        nodes.push(
          <a
            key={key}
            href={match[10]}
            target={match[10].startsWith('http') ? '_blank' : undefined}
            rel={match[10].startsWith('http') ? 'noreferrer noopener' : undefined}
            className="font-semibold text-[#D9411F] underline underline-offset-2 hover:text-[#0C0C0E]"
          >
            {match[9]}
          </a>,
        );
      } else {
        nodes.push(match[9]);
      }
    }
    lastIndex = pattern.lastIndex;
  }

  if (lastIndex < text.length) {
    nodes.push(text.slice(lastIndex));
  }
  return nodes;
}

export function BlogMarkdownContent({ markdown }: { markdown: string }) {
  const lines = String(markdown || '').replace(/\r\n/g, '\n').split('\n');
  const blocks: React.ReactNode[] = [];
  let i = 0;

  while (i < lines.length) {
    const raw = lines[i];
    const line = raw.trim();

    if (!line) {
      i += 1;
      continue;
    }

    // Fenced code block
    if (line.startsWith('```')) {
      const lang = line.slice(3).trim();
      const codeLines: string[] = [];
      i += 1;
      while (i < lines.length && !lines[i].trim().startsWith('```')) {
        codeLines.push(lines[i]);
        i += 1;
      }
      i += 1;
      blocks.push(
        <div key={`code-${i}`} className="my-6 rounded-[18px] bg-[#0C0C0E] text-zinc-100 p-4 sm:p-5 overflow-x-auto shadow-md">
          {lang && (
            <div className="text-[10px] font-bold uppercase tracking-wider text-[#FF5A36] mb-2">{lang}</div>
          )}
          <pre className="text-[13px] leading-[1.6] font-mono whitespace-pre">{codeLines.join('\n')}</pre>
        </div>,
      );
      continue;
    }

    // Horizontal rule
    if (/^(---|\*\*\*|___)$/.test(line)) {
      blocks.push(<hr key={`hr-${i}`} className="my-8 border-zinc-200" />);
      i += 1;
      continue;
    }

    // Block image
    const imgMatch = line.match(/^!\[([^\]]*)\]\(([^)]+)\)$/);
    if (imgMatch && isSafeHref(imgMatch[2])) {
      blocks.push(
        <figure key={`img-${i}`} className="my-7">
          <img
            src={imgMatch[2]}
            alt={imgMatch[1]}
            className="w-full rounded-[22px] object-cover max-h-[460px] shadow-md"
          />
          {imgMatch[1] && (
            <figcaption className="mt-2.5 text-center text-[12.5px] text-zinc-500 font-medium">
              {imgMatch[1]}
            </figcaption>
          )}
        </figure>,
      );
      i += 1;
      continue;
    }

    // Headings
    if (line.startsWith('### ')) {
      blocks.push(
        <h4 key={`h3-${i}`} className="mt-8 mb-3 font-extrabold text-[#0C0C0E] text-[19px] sm:text-[21px] leading-[1.25] tracking-tight">
          {renderInline(line.slice(4), `h3-${i}`)}
        </h4>,
      );
      i += 1;
      continue;
    }
    if (line.startsWith('## ')) {
      blocks.push(
        <h3 key={`h2-${i}`} className="mt-10 mb-3.5 font-extrabold text-[#0C0C0E] text-[22px] sm:text-[25px] leading-[1.2] tracking-tight">
          {renderInline(line.slice(3), `h2-${i}`)}
        </h3>,
      );
      i += 1;
      continue;
    }
    if (line.startsWith('# ')) {
      blocks.push(
        <h2 key={`h1-${i}`} className="mt-10 mb-4 font-extrabold text-[#0C0C0E] text-[26px] sm:text-[30px] leading-[1.16] tracking-tight">
          {renderInline(line.slice(2), `h1-${i}`)}
        </h2>,
      );
      i += 1;
      continue;
    }

    // Blockquote / callout
    if (line.startsWith('>')) {
      const quoteLines: string[] = [];
      while (i < lines.length && lines[i].trim().startsWith('>')) {
        quoteLines.push(lines[i].trim().replace(/^>\s?/, ''));
        i += 1;
      }
      const first = quoteLines[0] || '';
      const calloutMatch = first.match(/^\[!(NOTE|TIP|WARNING)\]\s*(.*)$/i);
      if (calloutMatch) {
        const kind = calloutMatch[1].toUpperCase();
        const rest = [calloutMatch[2], ...quoteLines.slice(1)].filter(Boolean).join(' ');
        const tone =
          kind === 'WARNING'
            ? 'border-amber-500 bg-amber-50 text-amber-950'
            : kind === 'TIP'
              ? 'border-[#22C55E] bg-emerald-50 text-emerald-950'
              : 'border-[#FF5A36] bg-orange-50 text-[#0C0C0E]';
        blocks.push(
          <aside key={`callout-${i}`} className={`my-6 rounded-[18px] border-l-4 px-5 py-4 text-[14.5px] leading-[1.6] ${tone}`}>
            <div className="text-[11px] font-extrabold uppercase tracking-wider mb-1 opacity-80">{kind}</div>
            <p>{renderInline(rest, `co-${i}`)}</p>
          </aside>,
        );
      } else {
        blocks.push(
          <blockquote
            key={`bq-${i}`}
            className="my-6 border-l-4 border-[#FF5A36] pl-5 py-1 italic text-[#27272A] text-[16px] sm:text-[17px] leading-[1.65]"
          >
            {quoteLines.map((ql, qIdx) => (
              <p key={qIdx}>{renderInline(ql, `bq-${i}-${qIdx}`)}</p>
            ))}
          </blockquote>,
        );
      }
      continue;
    }

    // Unordered list
    if (/^[-*]\s+/.test(line)) {
      const items: string[] = [];
      while (i < lines.length && /^[-*]\s+/.test(lines[i].trim())) {
        items.push(lines[i].trim().replace(/^[-*]\s+/, ''));
        i += 1;
      }
      blocks.push(
        <ul key={`ul-${i}`} className="my-5 space-y-2 pl-5 list-disc text-[#18181B] text-[15px] sm:text-[16px] leading-[1.68]">
          {items.map((item, idx) => (
            <li key={idx}>{renderInline(item, `ul-${i}-${idx}`)}</li>
          ))}
        </ul>,
      );
      continue;
    }

    // Ordered list
    if (/^\d+\.\s+/.test(line)) {
      const items: string[] = [];
      while (i < lines.length && /^\d+\.\s+/.test(lines[i].trim())) {
        items.push(lines[i].trim().replace(/^\d+\.\s+/, ''));
        i += 1;
      }
      blocks.push(
        <ol key={`ol-${i}`} className="my-5 space-y-2 pl-5 list-decimal text-[#18181B] text-[15px] sm:text-[16px] leading-[1.68]">
          {items.map((item, idx) => (
            <li key={idx}>{renderInline(item, `ol-${i}-${idx}`)}</li>
          ))}
        </ol>,
      );
      continue;
    }

    // Paragraph (gather contiguous non-block lines)
    const paraLines: string[] = [];
    while (
      i < lines.length &&
      lines[i].trim() &&
      !/^(#{1,3}\s|>|[-*]\s|\d+\.\s|```|---|\*\*\*|___)/.test(lines[i].trim()) &&
      !/^!\[([^\]]*)\]\(([^)]+)\)$/.test(lines[i].trim())
    ) {
      paraLines.push(lines[i].trim());
      i += 1;
    }
    if (paraLines.length > 0) {
      blocks.push(
        <p key={`p-${i}`} className="my-4 text-[#18181B] text-[15px] sm:text-[16px] leading-[1.72]">
          {renderInline(paraLines.join(' '), `p-${i}`)}
        </p>,
      );
    }
  }

  return <div className="space-y-1">{blocks}</div>;
}
