import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { buildFcmMessage } from '../src/fcmPush.mjs';

function hasLoneSurrogate(str) {
  for (let i = 0; i < str.length; i += 1) {
    const code = str.charCodeAt(i);
    if (code >= 0xd800 && code <= 0xdbff) {
      const next = str.charCodeAt(i + 1);
      if (!(next >= 0xdc00 && next <= 0xdfff)) return true;
      i += 1;
    } else if (code >= 0xdc00 && code <= 0xdfff) {
      return true;
    }
  }
  return false;
}

describe('buildFcmMessage Challenger regression & boundary probes', () => {
  it('handles missing/blank fields, channel normalization, and platform casing', () => {
    const blank = buildFcmMessage({
      token: 'tok-blank',
      title: undefined,
      body: null,
      channel: '   ',
      data: null,
      platform: '   ',
    });
    assert.equal(blank.notification, undefined);
    assert.equal(blank.apns, undefined);
    assert.equal(blank.android.priority, 'HIGH');
    assert.equal(blank.data.title, '');
    assert.equal(blank.data.body, '');
    assert.equal(blank.data.channel, 'kruz_social_v2');

    const normalized = buildFcmMessage({
      token: 'tok-norm',
      channel: ' kruz_social ',
      data: { channel: 'override_me' },
    });
    assert.equal(normalized.data.channel, 'kruz_social_v2');

    const iosUpper = buildFcmMessage({
      token: 'tok-ios',
      title: 'Hello',
      body: 'World',
      channel: 'kruz_social',
      platform: ' IOS ',
    });
    assert.equal(iosUpper.android, undefined);
    assert.equal(iosUpper.apns.payload.aps.alert.title, 'Hello');
    assert.equal(iosUpper.apns.payload.aps.alert.body, 'World');
    assert.equal(iosUpper.data.channel, 'kruz_social_v2');
  });

  it('keeps multi-byte emojis + huge repost_note <= 3600 UTF-8 bytes with valid UTF-8', () => {
    const msg = buildFcmMessage({
      token: 'tok-emoji-repost',
      title: 'Group + Repost',
      body: '🔥'.repeat(120),
      channel: 'kruz_social',
      data: {
        notification_id: 'n-emoji-repost',
        kind: 'repost',
        repost_note: '✨'.repeat(950),
        recent_messages: [
          { id: 'm1', sender_id: 'u1', sender_name: 'Alice 🚀', body: 'Hello 🌍🔥' },
          { id: 'm2', sender_id: 'u2', sender_name: 'Bob 🎉', body: 'Meeting at 5pm ⏰' },
          { id: 'm3', sender_id: 'u3', sender_name: 'Cara 💯', body: 'On my way 🏃‍♀️💨' },
        ],
      },
    });
    const bytes = Buffer.byteLength(JSON.stringify(msg.data), 'utf8');
    assert.ok(bytes <= 3600, `Expected <= 3600 bytes, got ${bytes}`);
    assert.equal(hasLoneSurrogate(msg.data.body), false);
    assert.equal(hasLoneSurrogate(msg.data.repost_note || ''), false);
  });

  it('REGRESSION: compactRecentMessages must not split UTF-16 surrogate pairs at maxBodyChars boundary', () => {
    // Emoji 🔥 sits at UTF-16 indices 78..79 so slice(0, 79) splits the surrogate pair in half.
    const recent = [
      { id: 'm1', sender_id: 'u1', sender_name: 'A', body: `${'a'.repeat(78)}🔥${'z'.repeat(200)}` },
      { id: 'm2', sender_id: 'u2', sender_name: 'B', body: `${'b'.repeat(78)}🔥${'z'.repeat(200)}` },
      { id: 'm3', sender_id: 'u3', sender_name: 'C', body: `${'c'.repeat(78)}🔥${'z'.repeat(200)}` },
    ];
    const msg = buildFcmMessage({
      token: 'tok-surrogate',
      title: 'Group',
      body: 'Hello',
      data: {
        recent_messages: recent,
        extra_pad: 'p'.repeat(3000),
      },
    });
    const bytes = Buffer.byteLength(JSON.stringify(msg.data), 'utf8');
    assert.ok(bytes <= 3600, `Expected <= 3600 bytes, got ${bytes}`);
    const parsed = JSON.parse(msg.data.recent_messages);
    for (const item of parsed) {
      assert.equal(
        hasLoneSurrogate(item.body),
        false,
        `recent_messages[${item.id}].body contains a split UTF-16 lone surrogate: ${JSON.stringify(item.body)}`,
      );
    }
  });
});
