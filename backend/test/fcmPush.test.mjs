import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { buildFcmMessage } from '../src/fcmPush.mjs';

function assertDataOnlyAndroid(msg, expectedChannel = 'kruz_social_v2') {
  assert.equal(msg.notification, undefined, 'Android FCM payload must not contain top-level notification');
  assert.equal(msg.apns, undefined, 'Android FCM payload must not contain apns');
  assert.ok(msg.android, 'Android FCM payload must contain android block');
  assert.equal(msg.android.notification, undefined, 'Android FCM payload must not contain android.notification');
  assert.equal(msg.android.priority, 'HIGH');
  assert.equal(msg.data.channel, expectedChannel);
  for (const [k, v] of Object.entries(msg.data)) {
    assert.equal(typeof v, 'string', `data.${k} must be serialized as string`);
  }
  const bytes = Buffer.byteLength(JSON.stringify(msg.data), 'utf8');
  assert.ok(bytes <= 3600, `data payload size (${bytes} bytes) must stay <= 3600 bytes`);
}

describe('buildFcmMessage', () => {
  it('builds data-only Android payload for 1-on-1 DM and normalizes kruz_social -> kruz_social_v2', () => {
    const msg = buildFcmMessage({
      token: 'fcm-tok-dm',
      title: 'Ada Lovelace',
      body: 'Hey, are you coming to the study group?',
      channel: 'kruz_social',
      data: {
        notification_id: '11111111-1111-1111-1111-111111111111',
        kind: 'message',
        target_tab: 'chat',
        target_conversation_id: 'conv-dm-1',
        conversation_id: 'conv-dm-1',
        conversation_kind: 'dm',
        sender_name: 'Ada Lovelace',
        sender_handle: 'ada',
        actor_avatar_url: 'https://cdn.example.com/ada.jpg',
        is_story_reply: false,
        unused_null: null,
        unused_undef: undefined,
      },
    });

    assert.equal(msg.token, 'fcm-tok-dm');
    assertDataOnlyAndroid(msg, 'kruz_social_v2');
    assert.equal(msg.data.kind, 'message');
    assert.equal(msg.data.conversation_kind, 'dm');
    assert.equal(msg.data.target_conversation_id, 'conv-dm-1');
    assert.equal(msg.data.sender_name, 'Ada Lovelace');
    assert.equal(msg.data.actor_avatar_url, 'https://cdn.example.com/ada.jpg');
    assert.equal(msg.data.is_story_reply, 'false');
    assert.equal('unused_null' in msg.data, false);
    assert.equal('unused_undef' in msg.data, false);
  });

  it('builds data-only Android payload for group chat with 3 serialized recent_messages', () => {
    const recentMessages = [
      { id: 'm1', sender_id: 'u1', sender_name: 'Tunde', sender_handle: 'tunde', body: 'Who has the slides?', created_at: '2026-12-28T07:50:00Z' },
      { id: 'm2', sender_id: 'u2', sender_name: 'Chidi', sender_handle: 'chidi', body: 'Uploading now!', created_at: '2026-12-28T07:51:00Z' },
      { id: 'm3', sender_id: 'u3', sender_name: 'Zainab', sender_handle: 'zainab', body: 'Got them, thanks!', created_at: '2026-12-28T07:52:00Z' },
    ];

    const msg = buildFcmMessage({
      token: 'fcm-tok-group',
      title: 'CSC 401 Study Squad',
      body: 'Zainab: Got them, thanks!',
      channel: 'kruz_messages',
      data: {
        notification_id: '22222222-2222-2222-2222-222222222222',
        kind: 'message',
        target_tab: 'chat',
        target_conversation_id: 'conv-group-1',
        conversation_id: 'conv-group-1',
        conversation_kind: 'group',
        group_title: 'CSC 401 Study Squad',
        group_avatar_url: 'https://cdn.example.com/group.png',
        recent_messages: recentMessages,
      },
    });

    assertDataOnlyAndroid(msg, 'kruz_messages');
    assert.equal(msg.data.conversation_kind, 'group');
    assert.equal(msg.data.group_title, 'CSC 401 Study Squad');
    assert.equal(msg.data.group_avatar_url, 'https://cdn.example.com/group.png');
    const parsedRecent = JSON.parse(msg.data.recent_messages);
    assert.equal(parsedRecent.length, 3);
    assert.equal(parsedRecent[2].body, 'Got them, thanks!');
  });

  it('builds profile view payload', () => {
    const msg = buildFcmMessage({
      token: 'fcm-tok-pv',
      title: 'Kemi viewed your profile',
      body: '@kemi checked out your Kruz profile.',
      channel: 'kruz_social_v2',
      data: {
        notification_id: '33333333-3333-3333-3333-333333333333',
        kind: 'profile_visit',
        actor_handle: 'kemi',
        actor_avatar_url: 'https://cdn.example.com/kemi.jpg',
        target_tab: 'notifications',
      },
    });

    assertDataOnlyAndroid(msg, 'kruz_social_v2');
    assert.equal(msg.data.kind, 'profile_visit');
    assert.equal(msg.data.actor_handle, 'kemi');
    assert.equal(msg.data.actor_avatar_url, 'https://cdn.example.com/kemi.jpg');
  });

  it('builds subscribed post, suggested post, and community post payloads', () => {
    const postMsg = buildFcmMessage({
      token: 'fcm-tok-post',
      title: 'New post from @femi',
      body: 'Just shipped the new campus map!',
      channel: 'kruz_social',
      data: {
        notification_id: '44444444-4444-4444-4444-444444444444',
        kind: 'post',
        post_id: 'post-101',
        target_post_id: 'post-101',
        post_kind: 'pulse',
        actor_avatar_url: 'https://cdn.example.com/femi.jpg',
      },
    });
    assertDataOnlyAndroid(postMsg, 'kruz_social_v2');
    assert.equal(postMsg.data.kind, 'post');
    assert.equal(postMsg.data.post_id, 'post-101');
    assert.equal(postMsg.data.post_kind, 'pulse');

    const suggestedMsg = buildFcmMessage({
      token: 'fcm-tok-suggested',
      title: 'Suggested · @bisi',
      body: 'Best spots near the engineering faculty',
      channel: 'kruz_social_v2',
      data: {
        notification_id: '55555555-5555-5555-5555-555555555555',
        kind: 'suggested_post',
        post_id: 'post-102',
        post_kind: 'pulse',
        suggested: true,
      },
    });
    assertDataOnlyAndroid(suggestedMsg, 'kruz_social_v2');
    assert.equal(suggestedMsg.data.kind, 'suggested_post');
    assert.equal(suggestedMsg.data.post_id, 'post-102');
    assert.equal(suggestedMsg.data.suggested, 'true');

    const commMsg = buildFcmMessage({
      token: 'fcm-tok-comm',
      title: 'New post in Tech Builders',
      body: 'Seyi: Hackathon kickoff tonight',
      channel: 'kruz_social_v2',
      data: {
        notification_id: '66666666-6666-6666-6666-666666666666',
        kind: 'community_post',
        post_id: 'post-103',
        post_kind: 'squad',
        community_slug: 'tech-builders',
        community_name: 'Tech Builders',
        community_icon_url: 'https://cdn.example.com/comm.png',
      },
    });
    assertDataOnlyAndroid(commMsg, 'kruz_social_v2');
    assert.equal(commMsg.data.kind, 'community_post');
    assert.equal(commMsg.data.community_slug, 'tech-builders');
    assert.equal(commMsg.data.community_name, 'Tech Builders');
    assert.equal(commMsg.data.community_icon_url, 'https://cdn.example.com/comm.png');
  });

  it('builds comment, comment_reply, and like payloads', () => {
    const commentMsg = buildFcmMessage({
      token: 'fcm-tok-comment',
      title: 'Dara commented on your post',
      body: 'Love this breakdown!',
      data: {
        notification_id: '77777777-7777-7777-7777-777777777777',
        kind: 'comment',
        comment_id: 'cmt-1',
        post_id: 'post-200',
        post_kind: 'pulse',
      },
    });
    assertDataOnlyAndroid(commentMsg);
    assert.equal(commentMsg.data.kind, 'comment');
    assert.equal(commentMsg.data.comment_id, 'cmt-1');
    assert.equal(commentMsg.data.post_id, 'post-200');

    const replyMsg = buildFcmMessage({
      token: 'fcm-tok-reply',
      title: 'Sade replied to your comment',
      body: 'Completely agree.',
      data: {
        notification_id: '77777777-7777-7777-7777-777777777778',
        kind: 'comment_reply',
        comment_id: 'cmt-2',
        parent_comment_id: 'cmt-1',
        post_id: 'post-200',
      },
    });
    assertDataOnlyAndroid(replyMsg);
    assert.equal(replyMsg.data.kind, 'comment_reply');
    assert.equal(replyMsg.data.comment_id, 'cmt-2');

    const likeMsg = buildFcmMessage({
      token: 'fcm-tok-like',
      title: 'Yemi liked your post',
      body: 'Your post is getting attention',
      data: {
        notification_id: '88888888-8888-8888-8888-888888888888',
        kind: 'like',
        post_id: 'post-200',
      },
    });
    assertDataOnlyAndroid(likeMsg);
    assert.equal(likeMsg.data.kind, 'like');
    assert.equal(likeMsg.data.post_id, 'post-200');
  });

  it('builds repost, quote, and reel repost payloads with and without note', () => {
    const reelNoNote = buildFcmMessage({
      token: 'fcm-tok-reel1',
      title: 'Tobi reposted this video',
      body: 'Watch on Kruz Reels',
      data: {
        notification_id: '99999999-9999-9999-9999-999999999991',
        kind: 'repost',
        post_id: 'reel-1',
        post_kind: 'reel',
        repost_note: null,
      },
    });
    assertDataOnlyAndroid(reelNoNote);
    assert.equal(reelNoNote.data.kind, 'repost');
    assert.equal(reelNoNote.data.post_kind, 'reel');
    assert.equal('repost_note' in reelNoNote.data, false);
    assert.equal(reelNoNote.data.title, 'Tobi reposted this video');

    const reelWithNote = buildFcmMessage({
      token: 'fcm-tok-reel2',
      title: 'Tobi reposted this video and said This edit is fire!',
      body: 'This edit is fire!',
      data: {
        notification_id: '99999999-9999-9999-9999-999999999992',
        kind: 'repost',
        post_id: 'reel-1',
        post_kind: 'reel',
        repost_note: 'This edit is fire!',
      },
    });
    assertDataOnlyAndroid(reelWithNote);
    assert.equal(reelWithNote.data.repost_note, 'This edit is fire!');
    assert.equal(reelWithNote.data.title, 'Tobi reposted this video and said This edit is fire!');

    const quoteMsg = buildFcmMessage({
      token: 'fcm-tok-quote',
      title: 'Ngozi quoted your post',
      body: 'Wait until everyone sees this',
      data: {
        notification_id: '99999999-9999-9999-9999-999999999993',
        kind: 'quote',
        post_id: 'post-300',
        post_kind: 'pulse',
      },
    });
    assertDataOnlyAndroid(quoteMsg);
    assert.equal(quoteMsg.data.kind, 'quote');
  });

  it('builds 1-on-1, group, and multi-user incoming call payloads with 30s ttl and participant_avatars', () => {
    const directCall = buildFcmMessage({
      token: 'fcm-tok-call-1',
      title: 'Incoming voice call',
      body: 'Amaka is calling…',
      channel: 'kruz_calls',
      data: {
        notification_id: 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1',
        kind: 'call',
        call_id: 'call-1',
        call_type: 'voice',
        call_mode: 'direct',
        caller_name: 'Amaka',
        caller_avatar_url: 'https://cdn.example.com/amaka.jpg',
      },
    });
    assertDataOnlyAndroid(directCall, 'kruz_calls_v4');
    assert.equal(directCall.android.ttl, '30s');
    assert.equal(directCall.data.call_mode, 'direct');
    assert.equal(directCall.data.caller_avatar_url, 'https://cdn.example.com/amaka.jpg');

    const groupCall = buildFcmMessage({
      token: 'fcm-tok-call-2',
      title: 'Incoming group video call',
      body: 'Design Team · Started by Lola',
      channel: 'kruz_calls',
      data: {
        notification_id: 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa2',
        kind: 'call',
        call_id: 'call-2',
        call_type: 'video',
        call_mode: 'group',
        group_id: 'conv-grp-9',
        group_name: 'Design Team',
        group_avatar_url: 'https://cdn.example.com/design.png',
      },
    });
    assertDataOnlyAndroid(groupCall, 'kruz_calls_v4');
    assert.equal(groupCall.android.ttl, '30s');
    assert.equal(groupCall.data.call_mode, 'group');
    assert.equal(groupCall.data.group_name, 'Design Team');
    assert.equal(groupCall.data.group_avatar_url, 'https://cdn.example.com/design.png');

    const multiCall = buildFcmMessage({
      token: 'fcm-tok-call-3',
      title: 'Incoming group voice call',
      body: 'Ibrahim, Sade & 1 other',
      channel: 'kruz_calls',
      data: {
        notification_id: 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa3',
        kind: 'call',
        call_id: 'call-3',
        call_type: 'voice',
        call_mode: 'multi',
        participant_count: 3,
        participant_avatars: [
          { user_id: 'u1', name: 'Ibrahim', handle: 'ibrahim', avatar_url: 'https://cdn.example.com/ib.jpg' },
          { user_id: 'u2', name: 'Sade', handle: 'sade', avatar_url: 'https://cdn.example.com/sade.jpg' },
        ],
      },
    });
    assertDataOnlyAndroid(multiCall, 'kruz_calls_v4');
    assert.equal(multiCall.android.ttl, '30s');
    assert.equal(multiCall.data.call_mode, 'multi');
    assert.equal(multiCall.data.participant_count, '3');
    const parsedParticipants = JSON.parse(multiCall.data.participant_avatars);
    assert.equal(parsedParticipants.length, 2);
    assert.equal(parsedParticipants[0].name, 'Ibrahim');
    assert.equal(parsedParticipants[1].name, 'Sade');
  });

  it('preserves iOS APNs alert payload when platform === "ios"', () => {
    const iosMsg = buildFcmMessage({
      token: 'fcm-tok-ios',
      title: 'Ada Lovelace',
      body: 'See you at 5pm!',
      channel: 'kruz_social',
      platform: 'ios',
      data: {
        notification_id: 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb',
        kind: 'message',
        conversation_id: 'conv-1',
      },
    });

    assert.equal(iosMsg.android, undefined);
    assert.ok(iosMsg.apns);
    assert.equal(iosMsg.apns.headers['apns-priority'], '10');
    assert.equal(iosMsg.apns.headers['apns-push-type'], 'alert');
    assert.deepEqual(iosMsg.apns.payload.aps, {
      alert: {
        title: 'Ada Lovelace',
        body: 'See you at 5pm!',
      },
      sound: 'default',
      'content-available': 1,
    });
    assert.equal(iosMsg.data.channel, 'kruz_social_v2');
  });

  it('trims oversized recent_messages and body to keep data payload <= 3600 UTF-8 bytes', () => {
    const hugeBody = '🔥'.repeat(950); // 3800+ UTF-8 bytes alone
    const hugeRecent = [
      { id: 'm1', sender_id: 'u1', sender_name: 'Alice', sender_avatar_url: 'https://cdn.example.com/huge1.png', body: 'A'.repeat(1200) },
      { id: 'm2', sender_id: 'u2', sender_name: 'Bob', sender_avatar_url: 'https://cdn.example.com/huge2.png', body: 'B'.repeat(1200) },
      { id: 'm3', sender_id: 'u3', sender_name: 'Cara', sender_avatar_url: 'https://cdn.example.com/huge3.png', body: 'C'.repeat(1200) },
    ];

    const msg = buildFcmMessage({
      token: 'fcm-tok-big',
      title: 'Huge Group Chat',
      body: hugeBody,
      channel: 'kruz_messages',
      data: {
        notification_id: 'cccccccc-cccc-cccc-cccc-cccccccccccc',
        kind: 'message',
        conversation_kind: 'group',
        recent_messages: hugeRecent,
      },
    });

    assertDataOnlyAndroid(msg, 'kruz_messages');
    const bytes = Buffer.byteLength(JSON.stringify(msg.data), 'utf8');
    assert.ok(bytes <= 3600, `Expected <= 3600 bytes, got ${bytes}`);
    assert.ok(msg.data.body.length > 0, 'Body should be truncated cleanly rather than wiped unless required');
    // Verify valid UTF-8 round-trip (no broken surrogate pairs)
    assert.equal(Buffer.from(msg.data.body, 'utf8').toString('utf8'), msg.data.body);
  });

  it('progressively trims recent_messages previews while preserving 3 messages when body is normal', () => {
    const recent = [
      { id: 'm1', sender_id: 'u1', sender_name: 'Alice', sender_avatar_url: 'https://cdn.example.com/a.png', body: 'A'.repeat(1300) },
      { id: 'm2', sender_id: 'u2', sender_name: 'Bob', sender_avatar_url: 'https://cdn.example.com/b.png', body: 'B'.repeat(1300) },
      { id: 'm3', sender_id: 'u3', sender_name: 'Cara', sender_avatar_url: 'https://cdn.example.com/c.png', body: 'C'.repeat(1300) },
    ];

    const msg = buildFcmMessage({
      token: 'fcm-tok-trim-recent',
      title: 'Project Group',
      body: 'Cara sent a long message',
      channel: 'kruz_messages',
      data: {
        notification_id: 'dddddddd-dddd-dddd-dddd-dddddddddddd',
        kind: 'message',
        conversation_kind: 'group',
        recent_messages: recent,
      },
    });

    assertDataOnlyAndroid(msg, 'kruz_messages');
    const parsed = JSON.parse(msg.data.recent_messages);
    assert.equal(parsed.length, 3);
    assert.equal(parsed[0].sender_avatar_url, undefined);
    assert.ok(parsed[0].body.length <= 80);
  });

  it('protects recipient_user_id and recipient_handle from payload truncation under budget pressure', () => {
    const recent = [
      { id: 'm1', sender_id: 'u1', sender_name: 'Alice', body: 'A'.repeat(1300) },
      { id: 'm2', sender_id: 'u2', sender_name: 'Bob', body: 'B'.repeat(1300) },
      { id: 'm3', sender_id: 'u3', sender_name: 'Cara', body: 'C'.repeat(1300) },
    ];
    const msg = buildFcmMessage({
      token: 'fcm-tok-multi-acct',
      title: 'Oversized Alert',
      body: '🔥'.repeat(950),
      channel: 'kruz_messages',
      data: {
        notification_id: 'eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee',
        recipient_user_id: '22222222-3333-4444-5555-666666666666',
        recipient_handle: 'kruz',
        kind: 'message',
        conversation_id: 'conv-multi-1',
        recent_messages: recent,
      },
    });
    assertDataOnlyAndroid(msg, 'kruz_messages');
    assert.equal(msg.data.recipient_user_id, '22222222-3333-4444-5555-666666666666');
    assert.equal(msg.data.recipient_handle, 'kruz');
  });

  it('protects post_media_url, sticker_url, and custom_emoji_url under budget pressure', () => {
    const recent = [
      { id: 'm1', sender_id: 'u1', sender_name: 'Alice', body: 'A'.repeat(1300) },
      { id: 'm2', sender_id: 'u2', sender_name: 'Bob', body: 'B'.repeat(1300) },
      { id: 'm3', sender_id: 'u3', sender_name: 'Cara', body: 'C'.repeat(1300) },
    ];
    const msg = buildFcmMessage({
      token: 'fcm-tok-rich-media',
      title: 'Kruz',
      body: 'X'.repeat(800),
      channel: 'kruz_messages',
      data: {
        notification_id: 'ffffffff-ffff-ffff-ffff-ffffffffffff',
        kind: 'message',
        media_type: 'sticker',
        sticker_url: 'https://cdn.example.com/sticker.png',
        post_media_url: 'https://cdn.example.com/post.jpg',
        post_media_count: 3,
        post_media_is_video: false,
        custom_emoji_url: 'https://cdn.example.com/emoji.gif',
        custom_emoji_id: '1c98f3e8-f7a3-4a53-8c25-81fe13de98f7',
        recent_messages: recent,
      },
    });
    assertDataOnlyAndroid(msg, 'kruz_messages');
    assert.equal(msg.data.sticker_url, 'https://cdn.example.com/sticker.png');
    assert.equal(msg.data.post_media_url, 'https://cdn.example.com/post.jpg');
    assert.equal(msg.data.post_media_count, '3');
    assert.equal(msg.data.custom_emoji_url, 'https://cdn.example.com/emoji.gif');
  });

  it('sanitizes custom emoji & sticker text and sets mutable-content for iOS APNs alerts', () => {
    const emojiMsg = buildFcmMessage({
      token: 'apns-tok-emoji',
      title: 'Kruz',
      body: '<a:ggg:1c98f3e8-f7a3-4a53-8c25-81fe13de98f7>',
      channel: 'kruz_messages',
      platform: 'ios',
      data: {
        kind: 'message',
        custom_emoji_url: 'https://cdn.example.com/ggg.gif',
      },
    });
    assert.equal(emojiMsg.apns.payload.aps.alert.body, 'Sent an emoji');
    assert.equal(emojiMsg.apns.payload.aps['mutable-content'], 1);

    const stickerMsg = buildFcmMessage({
      token: 'apns-tok-sticker',
      title: 'Kruz',
      body: 'Sent a message',
      channel: 'kruz_messages',
      platform: 'ios',
      data: {
        kind: 'message',
        media_type: 'sticker',
        sticker_url: 'https://cdn.example.com/sticker.png',
      },
    });
    assert.equal(stickerMsg.apns.payload.aps.alert.body, 'Sticker');
    assert.equal(stickerMsg.apns.payload.aps['mutable-content'], 1);
  });
});

