import assert from 'node:assert/strict';
import test from 'node:test';

// Load backend server exports without starting a duplicate listener
process.env.KRUZ_DISABLE_AUTO_LISTEN = '1';
process.env.KRUZ_OG_WORKERS = '0';

const {
  buildShareHtml,
  resolvePostPreviewMediaUrl,
  resolvePostShareImage,
  stripTrackingParams,
} = await import('../src/server.mjs');

test('resolvePostPreviewMediaUrl uses post image, video cover only, or link preview image (never author avatar)', () => {
  // Image post
  assert.equal(
    resolvePostPreviewMediaUrl({
      media_json: [{ type: 'image', url: 'https://cdn.example.com/photo.jpg' }],
      author: { avatar_url: 'https://cdn.example.com/avatar.jpg' },
    }),
    'https://cdn.example.com/photo.jpg',
  );

  // Video post WITH cover/thumbnail
  assert.equal(
    resolvePostPreviewMediaUrl({
      media_json: [{ type: 'video', url: 'https://cdn.example.com/clip.mp4', thumbnail_url: 'https://cdn.example.com/cover.jpg' }],
      author: { avatar_url: 'https://cdn.example.com/avatar.jpg' },
    }),
    'https://cdn.example.com/cover.jpg',
  );

  // Video post WITHOUT cover/thumbnail -> null (triggers unique /og/post/<id>.png, NOT video or avatar)
  assert.equal(
    resolvePostPreviewMediaUrl({
      media_json: [{ type: 'video', url: 'https://cdn.example.com/clip.mp4' }],
      author: { avatar_url: 'https://cdn.example.com/avatar.jpg' },
    }),
    null,
  );

  // Text-only post with link preview image -> link preview image
  assert.equal(
    resolvePostPreviewMediaUrl({
      media_json: [],
      link_preview_json: { url: 'https://example.com/article', image: 'https://example.com/og.png' },
      author: { avatar_url: 'https://cdn.example.com/avatar.jpg' },
    }),
    'https://example.com/og.png',
  );

  // Text-only post without link preview -> null (triggers unique /og/post/<id>.png)
  assert.equal(
    resolvePostPreviewMediaUrl({
      media_json: [],
      author: { avatar_url: 'https://cdn.example.com/avatar.jpg' },
    }),
    null,
  );
});

test('stripTrackingParams removes ad/tracking params and keeps functional params', () => {
  assert.equal(
    stripTrackingParams('https://example.com/post?id=42&utm_source=x&fbclid=abc123&gclid=xyz&si=999'),
    'https://example.com/post?id=42',
  );
  assert.equal(
    stripTrackingParams('https://example.com/docs?page=2'),
    'https://example.com/docs?page=2',
  );
});

test('buildShareHtml serves pure OG tags to crawlers and smart app-link redirect to mobile browsers', () => {
  const botHtml = buildShareHtml({
    title: 'UNILAG Tech (k/unilag-tech) on Kruz',
    description: 'Join k/unilag-tech',
    canonicalUrl: 'https://app.kruzsocial.xyz/k/unilag-tech',
    imageUrl: 'https://cdn.example.com/comm-icon.png',
    cardType: 'summary',
    userAgent: 'WhatsApp/2.23.1 A',
  });
  assert.match(botHtml, /property="og:image" content="https:\/\/cdn\.example\.com\/comm-icon\.png"/);
  assert.match(botHtml, /name="twitter:card" content="summary"/);
  assert.doesNotMatch(botHtml, /<script>/);

  const androidHtml = buildShareHtml({
    title: 'Post on Kruz',
    description: 'Hello world',
    canonicalUrl: 'https://app.kruzsocial.xyz/post/1234',
    imageUrl: 'https://kruz-production.up.railway.app/og/post/1234.png',
    userAgent: 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 Mobile Safari/537.36',
  });
  assert.match(androidHtml, /package=com\.kruz\.app/);
  assert.match(androidHtml, /S\.browser_fallback_url=https%3A%2F%2Fapp\.kruzsocial\.xyz%2Fpost%2F1234/);
  assert.match(androidHtml, /Open in Kruz App/);

  const iosHtml = buildShareHtml({
    title: 'Group Chat on Kruz',
    description: 'Join our group',
    canonicalUrl: 'https://app.kruzsocial.xyz/g/ABCD1234',
    imageUrl: 'https://cdn.example.com/group-avatar.png',
    userAgent: 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148 Safari/604.1',
  });
  assert.match(iosHtml, /kruz:\/\/g\/ABCD1234/);
  assert.match(iosHtml, /Continue on Web/);
});

test('resolvePostShareImage prefers post image/video cover, falls back to author avatar (summary), then unique OG card', () => {
  // Image post -> post image (summary_large_image)
  assert.deepEqual(
    resolvePostShareImage({
      id: 'p1',
      media_json: [{ type: 'image', url: 'https://cdn.example.com/photo.jpg' }],
      author: { avatar_url: 'https://cdn.example.com/avatar.jpg' },
    }, 'https://kruz-production.up.railway.app'),
    { imageUrl: 'https://cdn.example.com/photo.jpg', cardType: 'summary_large_image' },
  );

  // Video post WITH cover -> video cover (summary_large_image)
  assert.deepEqual(
    resolvePostShareImage({
      id: 'p2',
      media_json: [{ type: 'video', url: 'https://cdn.example.com/clip.mp4', thumbnail_url: 'https://cdn.example.com/cover.jpg' }],
      author: { avatar_url: 'https://cdn.example.com/avatar.jpg' },
    }, 'https://kruz-production.up.railway.app'),
    { imageUrl: 'https://cdn.example.com/cover.jpg', cardType: 'summary_large_image' },
  );

  // Video post WITHOUT cover -> author avatar (compact summary card, NOT giant dark card)
  assert.deepEqual(
    resolvePostShareImage({
      id: 'p3',
      media_json: [{ type: 'video', url: 'https://cdn.example.com/clip.mp4' }],
      author: { avatar_url: 'https://cdn.example.com/avatar.jpg' },
    }, 'https://kruz-production.up.railway.app'),
    { imageUrl: 'https://cdn.example.com/avatar.jpg', cardType: 'summary' },
  );

  // Text-only post -> author avatar (compact summary card)
  assert.deepEqual(
    resolvePostShareImage({
      id: 'p4',
      media_json: [],
      author: { avatar_url: 'https://cdn.example.com/avatar.jpg' },
    }, 'https://kruz-production.up.railway.app'),
    { imageUrl: 'https://cdn.example.com/avatar.jpg', cardType: 'summary' },
  );

  // Text-only post where author has NO avatar -> unique /og/post/<id>.png fallback
  assert.deepEqual(
    resolvePostShareImage({
      id: 'p5',
      media_json: [],
      created_at: '2026-12-31T10:00:00Z',
      author: {},
    }, 'https://kruz-production.up.railway.app'),
    { imageUrl: 'https://kruz-production.up.railway.app/og/post/p5.png?v=2026-12-31T10%3A00%3A00Z', cardType: 'summary_large_image' },
  );
});
