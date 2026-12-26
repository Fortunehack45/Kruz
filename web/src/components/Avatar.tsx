import { useState } from 'react';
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
      {src && !imgFailed ? (
        <img
          src={src}
          alt={alt}
          loading="lazy"
          onError={() => setImgFailed(true)}
        />
      ) : (
        initials.slice(0, 2).toUpperCase()
      )}
    </div>
  );
}
