import SwiftUI

#if canImport(ActivityKit) && canImport(WidgetKit)
import ActivityKit
import WidgetKit

@available(iOS 16.2, *)
private enum KruzLiveColors {
    static let canvas = Color(red: 12.0 / 255.0, green: 12.0 / 255.0, blue: 14.0 / 255.0) // #0C0C0E
    static let card = Color(red: 21.0 / 255.0, green: 21.0 / 255.0, blue: 24.0 / 255.0)   // #151518
    static let brand = Color(red: 1.0, green: 90.0 / 255.0, blue: 54.0 / 255.0)           // #FF5A36
    static let emerald = Color(red: 34.0 / 255.0, green: 197.0 / 255.0, blue: 94.0 / 255.0)
}

@available(iOS 16.2, *)
public struct KruzCallLiveActivityWidget: Widget {
    public init() {}

    public var body: some WidgetConfiguration {
        ActivityConfiguration(for: KruzCallAttributes.self) { context in
            HStack(spacing: 12) {
                Circle()
                    .fill(KruzLiveColors.brand.opacity(0.16))
                    .frame(width: 42, height: 42)
                    .overlay(
                        Image(systemName: context.state.isVideo ? "video.fill" : "phone.fill")
                            .font(.system(size: 18, weight: .bold))
                            .foregroundColor(KruzLiveColors.brand)
                    )
                VStack(alignment: .leading, spacing: 2) {
                    Text(context.attributes.peerName)
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(.white)
                        .lineLimit(1)
                    HStack(spacing: 6) {
                        Text("\(context.attributes.callKind) · \(context.state.statusLabel)")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(context.state.isMuted ? .orange : KruzLiveColors.emerald)
                        Text(context.state.startedAt, style: .timer)
                            .font(.system(size: 12, weight: .bold).monospacedDigit())
                            .foregroundColor(.white.opacity(0.8))
                    }
                }
                Spacer()
                if let endUrl = URL(string: "kruz://shortcut/call/\(context.attributes.callId)?action=end") {
                    Link(destination: endUrl) {
                        Image(systemName: "phone.down.fill")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(.white)
                            .frame(width: 34, height: 34)
                            .background(Circle().fill(Color.red))
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .activityBackgroundTint(KruzLiveColors.canvas)
            .activitySystemActionForegroundColor(.white)
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    HStack(spacing: 8) {
                        Image(systemName: context.state.isVideo ? "video.fill" : "phone.fill")
                            .foregroundColor(KruzLiveColors.brand)
                        Text(context.attributes.callKind)
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(.white.opacity(0.8))
                    }
                }
                DynamicIslandExpandedRegion(.trailing) {
                    Text(context.state.startedAt, style: .timer)
                        .font(.system(size: 13, weight: .bold).monospacedDigit())
                        .foregroundColor(KruzLiveColors.emerald)
                }
                DynamicIslandExpandedRegion(.center) {
                    Text(context.attributes.peerName)
                        .font(.system(size: 15, weight: .heavy))
                        .foregroundColor(.white)
                        .lineLimit(1)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    HStack(spacing: 10) {
                        if let muteUrl = URL(string: "kruz://shortcut/call/\(context.attributes.callId)?action=mute") {
                            Link(destination: muteUrl) {
                                Label(context.state.isMuted ? "Unmute" : "Mute", systemImage: context.state.isMuted ? "mic.slash.fill" : "mic.fill")
                                    .font(.system(size: 12.5, weight: .bold))
                                    .foregroundColor(.white)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 34)
                                    .background(Capsule().fill(context.state.isMuted ? KruzLiveColors.brand : KruzLiveColors.card))
                            }
                        }
                        if let endUrl = URL(string: "kruz://shortcut/call/\(context.attributes.callId)?action=end") {
                            Link(destination: endUrl) {
                                Label("End", systemImage: "phone.down.fill")
                                    .font(.system(size: 12.5, weight: .bold))
                                    .foregroundColor(.white)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 34)
                                    .background(Capsule().fill(Color.red))
                            }
                        }
                    }
                }
            } compactLeading: {
                Image(systemName: context.state.isMuted ? "mic.slash.fill" : (context.state.isVideo ? "video.fill" : "phone.fill"))
                    .foregroundColor(KruzLiveColors.brand)
            } compactTrailing: {
                Text(context.state.startedAt, style: .timer)
                    .font(.system(size: 11, weight: .bold).monospacedDigit())
                    .foregroundColor(KruzLiveColors.emerald)
                    .frame(maxWidth: 48)
            } minimal: {
                Image(systemName: "waveform")
                    .foregroundColor(KruzLiveColors.brand)
            }
            .widgetURL(URL(string: "kruz://shortcut/call/\(context.attributes.callId)"))
            .keylineTint(KruzLiveColors.brand)
        }
    }
}

@available(iOS 16.2, *)
public struct KruzSpaceLiveActivityWidget: Widget {
    public init() {}

    public var body: some WidgetConfiguration {
        ActivityConfiguration(for: KruzSpaceAttributes.self) { context in
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 10) {
                    Circle()
                        .fill(KruzLiveColors.brand)
                        .frame(width: 8, height: 8)
                    Text(context.state.isReplay ? "REPLAY" : "LIVE SPACE")
                        .font(.system(size: 10.5, weight: .heavy))
                        .foregroundColor(KruzLiveColors.brand)
                    Spacer()
                    Text("\(context.state.listenersCount) listening")
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundColor(.white.opacity(0.75))
                }
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(context.attributes.title)
                            .font(.system(size: 14.5, weight: .bold))
                            .foregroundColor(.white)
                            .lineLimit(1)
                        Text("\(context.attributes.hostName) · \(context.state.speakerLabel)")
                            .font(.system(size: 12))
                            .foregroundColor(.white.opacity(0.72))
                            .lineLimit(1)
                    }
                    Spacer()
                    if let toggleUrl = URL(string: "kruz://shortcut/space/\(context.attributes.spaceId)?action=toggle") {
                        Link(destination: toggleUrl) {
                            Image(systemName: context.state.isPlaying ? "pause.fill" : "play.fill")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 34, height: 34)
                                .background(Circle().fill(KruzLiveColors.card))
                        }
                    }
                    if let stopUrl = URL(string: "kruz://shortcut/space/\(context.attributes.spaceId)?action=stop") {
                        Link(destination: stopUrl) {
                            Image(systemName: "xmark")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 34, height: 34)
                                .background(Circle().fill(Color.red.opacity(0.85)))
                        }
                    }
                }
                if context.state.isReplay {
                    ProgressView(value: min(1.0, max(0.0, context.state.progress)))
                        .tint(KruzLiveColors.brand)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .activityBackgroundTint(KruzLiveColors.canvas)
            .activitySystemActionForegroundColor(.white)
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    HStack(spacing: 5) {
                        Circle().fill(KruzLiveColors.brand).frame(width: 7, height: 7)
                        Text(context.state.isReplay ? "REPLAY" : "LIVE")
                            .font(.system(size: 11, weight: .heavy))
                            .foregroundColor(KruzLiveColors.brand)
                    }
                }
                DynamicIslandExpandedRegion(.trailing) {
                    Text("\(context.state.listenersCount)")
                        .font(.system(size: 12, weight: .bold).monospacedDigit())
                        .foregroundColor(.white.opacity(0.85))
                }
                DynamicIslandExpandedRegion(.center) {
                    Text(context.attributes.title)
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(.white)
                        .lineLimit(1)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    HStack(spacing: 10) {
                        if let toggleUrl = URL(string: "kruz://shortcut/space/\(context.attributes.spaceId)?action=toggle") {
                            Link(destination: toggleUrl) {
                                Label(context.state.isPlaying ? "Pause" : "Play", systemImage: context.state.isPlaying ? "pause.fill" : "play.fill")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(.white)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 32)
                                    .background(Capsule().fill(KruzLiveColors.card))
                            }
                        }
                        if let stopUrl = URL(string: "kruz://shortcut/space/\(context.attributes.spaceId)?action=stop") {
                            Link(destination: stopUrl) {
                                Label("Leave", systemImage: "xmark")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(.white)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 32)
                                    .background(Capsule().fill(KruzLiveColors.brand))
                            }
                        }
                    }
                }
            } compactLeading: {
                Image(systemName: "dot.radiowaves.left.and.right")
                    .foregroundColor(KruzLiveColors.brand)
            } compactTrailing: {
                Text(context.state.isReplay ? "\(Int(context.state.progress * 100))%" : "LIVE")
                    .font(.system(size: 10.5, weight: .heavy))
                    .foregroundColor(KruzLiveColors.brand)
            } minimal: {
                Image(systemName: "dot.radiowaves.left.and.right")
                    .foregroundColor(KruzLiveColors.brand)
            }
            .widgetURL(URL(string: "kruz://shortcut/space/\(context.attributes.spaceId)"))
            .keylineTint(KruzLiveColors.brand)
        }
    }
}

@available(iOS 16.2, *)
public struct KruzUploadLiveActivityWidget: Widget {
    public init() {}

    public var body: some WidgetConfiguration {
        ActivityConfiguration(for: KruzUploadAttributes.self) { context in
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Image(systemName: context.state.isCompleted ? "checkmark.circle.fill" : "arrow.up.circle.fill")
                        .foregroundColor(context.state.isCompleted ? KruzLiveColors.emerald : KruzLiveColors.brand)
                    Text(context.state.statusLabel)
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(.white)
                        .lineLimit(1)
                    Spacer()
                    Text("\(Int(min(1.0, max(0.0, context.state.progress)) * 100))%")
                        .font(.system(size: 12.5, weight: .bold).monospacedDigit())
                        .foregroundColor(context.state.isCompleted ? KruzLiveColors.emerald : KruzLiveColors.brand)
                }
                ProgressView(value: min(1.0, max(0.0, context.state.progress)))
                    .tint(context.state.isCompleted ? KruzLiveColors.emerald : KruzLiveColors.brand)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .activityBackgroundTint(KruzLiveColors.canvas)
            .activitySystemActionForegroundColor(.white)
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Image(systemName: context.state.isCompleted ? "checkmark.circle.fill" : "arrow.up.circle.fill")
                        .foregroundColor(context.state.isCompleted ? KruzLiveColors.emerald : KruzLiveColors.brand)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    Text("\(Int(min(1.0, max(0.0, context.state.progress)) * 100))%")
                        .font(.system(size: 13, weight: .bold).monospacedDigit())
                        .foregroundColor(.white)
                }
                DynamicIslandExpandedRegion(.center) {
                    Text(context.state.statusLabel)
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(.white)
                        .lineLimit(1)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    ProgressView(value: min(1.0, max(0.0, context.state.progress)))
                        .tint(context.state.isCompleted ? KruzLiveColors.emerald : KruzLiveColors.brand)
                }
            } compactLeading: {
                Image(systemName: context.state.isCompleted ? "checkmark.circle.fill" : "arrow.up.circle.fill")
                    .foregroundColor(context.state.isCompleted ? KruzLiveColors.emerald : KruzLiveColors.brand)
            } compactTrailing: {
                Text("\(Int(min(1.0, max(0.0, context.state.progress)) * 100))%")
                    .font(.system(size: 11, weight: .bold).monospacedDigit())
                    .foregroundColor(.white)
            } minimal: {
                Image(systemName: "arrow.up.circle.fill")
                    .foregroundColor(KruzLiveColors.brand)
            }
            .keylineTint(KruzLiveColors.brand)
        }
    }
}
#endif
