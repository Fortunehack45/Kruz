import { useEffect, useState } from 'react';
import type { AvatarShape } from '../types';

interface AvatarProps {
  initials: string;
  color: string;
  src?: string;
  alt?: string;
  shape?: AvatarShape;
  size?: number;
}

export function Avatar({ initials, color, src, alt = '', shape = 'circle', size = 38 }: AvatarProps) {
  const [imgFailed, setImgFailed] = useState(false);
  const [retryCount, setRetryCount] = useState(0);

  useEffect(() => {
    setImgFailed(false);
    setRetryCount(0);
  }, [src]);

  const cleanSrc = src && src.trim() && src.trim().toLowerCase() !== 'null' ? src.trim() : undefined;
  const resolvedSrc = cleanSrc
    ? retryCount > 0 && /^https?:\/\//i.test(cleanSrc)
      ? `${cleanSrc}${cleanSrc.includes('?') ? '&' : '?'}_r=${retryCount}`
      : cleanSrc
    : undefined;

  const handleError = () => {
    if (cleanSrc && retryCount < 1 && /^https?:\/\//i.test(cleanSrc)) {
      window.setTimeout(() => {
        setRetryCount((c) => c + 1);
      }, 600);
    } else {
      setImgFailed(true);
    }
  };

  return (
    <div
      className={`avatar ${shape}`}
      style={{
        width: size,
        height: size,
        backgroundColor: color,
        fontSize: Math.max(10, Math.round(size * 0.36)),
      }}
      aria-hidden={alt ? undefined : true}
    >
      {resolvedSrc && !imgFailed ? (
        <img
          src={resolvedSrc}
          alt={alt}
          loading="lazy"
          decoding="async"
          referrerPolicy="no-referrer"
          onError={handleError}
        />
      ) : (
        initials.slice(0, 2).toUpperCase()
      )}
    </div>
  );
}
