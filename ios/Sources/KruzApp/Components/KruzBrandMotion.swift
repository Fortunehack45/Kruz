import SwiftUI
import UIKit
import PhotosUI

/// Exact #FF4F04 Kruz rounded-triangle mascot mark (iOS parity).
struct KruzLogoMark: View {
    var size: CGFloat = 24
    var eyeOffsetX: CGFloat = 0
    var eyeBlinkY: CGFloat = 1
    var color: Color = Color(red: 1.0, green: 0.310, blue: 0.016)
    var eyeColor: Color = .white

    var body: some View {
        GeometryReader { geo in
            let s = min(geo.size.width, geo.size.height) / 100.0
            ZStack {
                Path { path in
                    path.move(to: CGPoint(x: 44.8 * s, y: 18.8 * s))
                    path.addQuadCurve(to: CGPoint(x: 55.2 * s, y: 18.8 * s), control: CGPoint(x: 50.0 * s, y: 10.0 * s))
                    path.addLine(to: CGPoint(x: 89.2 * s, y: 78.6 * s))
                    path.addQuadCurve(to: CGPoint(x: 84.2 * s, y: 87.3 * s), control: CGPoint(x: 94.2 * s, y: 87.3 * s))
                    path.addLine(to: CGPoint(x: 15.8 * s, y: 87.3 * s))
                    path.addQuadCurve(to: CGPoint(x: 10.8 * s, y: 78.6 * s), control: CGPoint(x: 5.8 * s, y: 87.3 * s))
                    path.closeSubpath()
                }
                .fill(color)

                RoundedRectangle(cornerRadius: 2.8 * s)
                    .fill(eyeColor)
                    .frame(width: 5.6 * s, height: 12.8 * s * max(0.08, eyeBlinkY))
                    .rotationEffect(.degrees(23))
                    .position(x: (42.2 + eyeOffsetX) * s, y: 43.2 * s)

                RoundedRectangle(cornerRadius: 2.8 * s)
                    .fill(eyeColor)
                    .frame(width: 5.6 * s, height: 12.8 * s * max(0.08, eyeBlinkY))
                    .rotationEffect(.degrees(-23))
                    .position(x: (57.8 + eyeOffsetX) * s, y: 43.2 * s)
            }
        }
        .frame(width: size, height: size)
    }
}

/// X-style rounded-square affiliate badge displaying the affiliated organization's avatar.
struct KruzAffiliateBadge: View {
    let orgName: String
    var avatarUrl: String? = nil
    var size: CGFloat = 15
    let palette: KruzPalette

    private var initials: String {
        let parts = orgName.split(separator: " ").compactMap { $0.first }
        let s = parts.prefix(2).map(String.init).joined().uppercased()
        return s.isEmpty ? "KZ" : s
    }

    var body: some View {
        let corner = max(3, size * 0.24)
        ZStack {
            RoundedRectangle(cornerRadius: corner)
                .fill(palette.bgCard)
            if let raw = avatarUrl, !raw.isEmpty, let url = URL(string: raw) {
                KruzCachedAsyncImage(url: url, maxPixelSize: 64, contentMode: .fill) {
                    Text(initials)
                        .font(.system(size: max(6.5, size * 0.45), weight: .heavy))
                        .foregroundColor(palette.brand)
                }
            } else {
                Text(initials)
                    .font(.system(size: max(6.5, size * 0.45), weight: .heavy))
                    .foregroundColor(palette.brand)
            }
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: corner))
        .overlay(RoundedRectangle(cornerRadius: corner).stroke(palette.borderStrong, lineWidth: 1))
        .accessibilityLabel("Affiliated with \(orgName)")
    }
}

/// Pull-to-refresh badge matching the exact post card surface (`palette.bgSubtle`)
/// with the #FF4F04 tapered comet ring flush on the outer edge (zero outer black rim).
struct KruzTaperedRingLoader: View {
    let palette: KruzPalette
    var size: CGFloat = 48
    var pullProgress: CGFloat? = nil

    @State private var phase: Double = 0

    var body: some View {
        let strokeBase = max(2.2, size * 0.062)
        let maxStroke = strokeBase * 1.12
        let inset = maxStroke * 0.5
        let trackColor = palette.borderStrong
        let headDeg = (phase * 360.0) + (sin(phase * 2.0 * .pi) * 26.0) - 90.0
        let spanDeg = 110.0 + (sin(phase * 2.0 * .pi) * 52.0)
        let eyeRad = headDeg * .pi / 180.0
        let ex = pullProgress == nil ? CGFloat(cos(eyeRad) * 4.4) : 0
        let blink: CGFloat = (pullProgress == nil && phase > 0.90 && phase < 0.96) ? 0.14 : 1.0

        ZStack {
            Circle()
                .fill(palette.bgSubtle)
                .shadow(color: .black.opacity(0.24), radius: 6, y: 3)

            Circle()
                .inset(by: inset)
                .stroke(trackColor, lineWidth: strokeBase * 0.92)

            if let prog = pullProgress {
                Circle()
                    .inset(by: inset)
                    .trim(from: 0, to: min(1, max(0.01, prog)))
                    .stroke(Color(red: 1.0, green: 0.310, blue: 0.016), style: StrokeStyle(lineWidth: maxStroke, lineCap: .round))
                    .rotationEffect(.degrees(-90))
            } else {
                let segs = 14
                ForEach(0..<segs, id: \.self) { i in
                    let frac = Double(i + 1) / Double(segs)
                    let startAngle = (headDeg - spanDeg + Double(i) * (spanDeg / Double(segs)))
                    let endAngle = startAngle + (spanDeg / Double(segs)) + 1.2
                    Circle()
                        .inset(by: inset)
                        .trim(from: 0, to: max(0.004, (endAngle - startAngle) / 360.0))
                        .stroke(
                            Color(red: 1.0, green: 0.310, blue: 0.016).opacity(pow(frac, 1.5)),
                            style: StrokeStyle(lineWidth: strokeBase * CGFloat(0.62 + frac * 0.50), lineCap: .round)
                        )
                        .rotationEffect(.degrees(startAngle))
                }
            }

            KruzLogoMark(size: size * 0.48, eyeOffsetX: ex, eyeBlinkY: blink)
        }
        .frame(width: size, height: size)
        .onAppear {
            guard pullProgress == nil else { return }
            withAnimation(.linear(duration: 1.15).repeatForever(autoreverses: false)) {
                phase = 1.0
            }
        }
    }
}

/// Welcome screen honoring https://pin.it/2Dv0awXh4 in Kruz #000000 + #FF4F04 identity.
struct KruzWelcomeView: View {
    let onGetStarted: () -> Void
    let onLogin: () -> Void

    @Environment(\.openURL) private var openURL
    @State private var blinkY: CGFloat = 1
    @State private var lookX: CGFloat = 0
    @State private var bobY: CGFloat = 0
    @State private var tiltDeg: Double = 0
    @State private var noticeMessage: String? = nil
    @State private var blinkTimer: Timer? = nil

    var body: some View {
        ZStack(alignment: .bottom) {
            Color.black.ignoresSafeArea()

            VStack(spacing: 0) {
                HStack {
                    (Text("kruz").foregroundColor(.white)
                     + Text(".").foregroundColor(Color(red: 1.0, green: 0.310, blue: 0.016)))
                        .font(.system(size: 21, weight: .heavy))
                    Spacer()
                }
                .padding(.horizontal, 24)
                .padding(.top, 14)

                Spacer().frame(height: 52)

                Text("Your crowd")
                    .font(.system(size: 31, weight: .heavy))
                    .foregroundColor(.black)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 8)
                    .background(Color(red: 0.96, green: 0.96, blue: 0.97))
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                    .rotationEffect(.degrees(-3))

                Text("all right here")
                    .font(.system(size: 31, weight: .heavy))
                    .foregroundColor(.white)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 8)
                    .background(Color(red: 1.0, green: 0.310, blue: 0.016))
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                    .rotationEffect(.degrees(2.2))
                    .offset(x: 8, y: -6)

                Text("Hang out, share moments, stay close.")
                    .font(.system(size: 14.5))
                    .foregroundColor(.white.opacity(0.68))
                    .multilineTextAlignment(.center)
                    .padding(.top, 18)

                Spacer()
            }

            // Pure single triangle extending off both sides & past bottom (zero rectangle)
            GeometryReader { geo in
                let w = geo.size.width
                let h = geo.size.height
                let s = max(w / 78.0, h / 96.0)
                let offsetX = (w - 100.0 * s) / 2.0
                ZStack {
                    Path { path in
                        path.move(to: CGPoint(x: offsetX + 44.5 * s, y: 14.0 * s))
                        path.addQuadCurve(
                            to: CGPoint(x: offsetX + 55.5 * s, y: 14.0 * s),
                            control: CGPoint(x: offsetX + 50.0 * s, y: 5.0 * s)
                        )
                        path.addLine(to: CGPoint(x: offsetX + 132.0 * s, y: 146.0 * s))
                        path.addLine(to: CGPoint(x: offsetX - 32.0 * s, y: 146.0 * s))
                        path.closeSubpath()
                    }
                    .fill(Color(red: 1.0, green: 0.310, blue: 0.016))

                    RoundedRectangle(cornerRadius: 2.8 * s)
                        .fill(Color.white)
                        .frame(width: 5.6 * s, height: 12.8 * s * max(0.06, blinkY))
                        .rotationEffect(.degrees(23))
                        .position(x: offsetX + (42.5 + lookX) * s, y: 42.5 * s)

                    RoundedRectangle(cornerRadius: 2.8 * s)
                        .fill(Color.white)
                        .frame(width: 5.6 * s, height: 12.8 * s * max(0.06, blinkY))
                        .rotationEffect(.degrees(-23))
                        .position(x: offsetX + (57.5 + lookX) * s, y: 42.5 * s)
                }
            }
            .frame(maxHeight: 460)
            .rotationEffect(.degrees(tiltDeg), anchor: .bottom)
            .offset(y: 28 + bobY)
            .ignoresSafeArea(edges: .bottom)
            .onAppear {
                withAnimation(.easeInOut(duration: 2.2).repeatForever(autoreverses: true)) {
                    bobY = -3
                    tiltDeg = 0.75
                    lookX = 3.8
                }
                blinkTimer?.invalidate()
                blinkTimer = Timer.scheduledTimer(withTimeInterval: 4.4, repeats: true) { _ in
                    withAnimation(.easeInOut(duration: 0.09)) { blinkY = 0.08 }
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.10) {
                        withAnimation(.easeInOut(duration: 0.09)) { blinkY = 1.0 }
                    }
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.24) {
                        withAnimation(.easeInOut(duration: 0.09)) { blinkY = 0.08 }
                    }
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.34) {
                        withAnimation(.easeInOut(duration: 0.09)) { blinkY = 1.0 }
                    }
                }
            }
            .onDisappear {
                blinkTimer?.invalidate()
                blinkTimer = nil
            }

            VStack(spacing: 11) {
                if let noticeMessage {
                    Text(noticeMessage)
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundColor(.white)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .background(Capsule().fill(Color(red: 0.14, green: 0.14, blue: 0.16)))
                }
                HStack(spacing: 10) {
                    Button {
                        noticeMessage = "Continue with Google is currently unavailable. Please sign in with your phone number or email."
                    } label: {
                        HStack(spacing: 7) {
                            Image(systemName: "g.circle.fill").font(.system(size: 16))
                            Text("Google").font(.system(size: 14.5, weight: .bold))
                        }
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 48)
                        .background(Capsule().fill(Color(red: 0.12, green: 0.12, blue: 0.14)))
                        .overlay(Capsule().stroke(Color.white.opacity(0.18), lineWidth: 1))
                        .opacity(0.55)
                    }
                    Button {
                        noticeMessage = "Sign in with Apple is coming soon."
                    } label: {
                        HStack(spacing: 7) {
                            Image(systemName: "apple.logo").font(.system(size: 16))
                            Text("Apple").font(.system(size: 14.5, weight: .bold))
                        }
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 48)
                        .background(Capsule().fill(Color(red: 0.12, green: 0.12, blue: 0.14)))
                        .overlay(Capsule().stroke(Color.white.opacity(0.18), lineWidth: 1))
                    }
                }
                Button(action: onGetStarted) {
                    Text("Get Started")
                        .font(.system(size: 16, weight: .heavy))
                        .foregroundColor(.black)
                        .frame(maxWidth: .infinity)
                        .frame(height: 54)
                        .background(Color.white)
                        .clipShape(Capsule())
                }
                Button(action: onLogin) {
                    (Text("Already have an account? ").foregroundColor(.white.opacity(0.88))
                     + Text("Log in").foregroundColor(.white).fontWeight(.heavy).underline())
                        .font(.system(size: 13.5))
                }
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 28)
        }
    }
}

/// Crisp 1.15s splash reveal consuming all taps so no touch leaks onto Home underneath.
struct KruzSplashOverlayView: View {
    let palette: KruzPalette
    let onFinished: () -> Void
    @State private var scale: CGFloat = 0.24
    @State private var blinkY: CGFloat = 0.08

    var body: some View {
        ZStack {
            palette.bgCanvas.ignoresSafeArea()
            KruzLogoMark(size: 86, eyeBlinkY: blinkY)
                .scaleEffect(scale)
        }
        .contentShape(Rectangle())
        .onTapGesture {}
        .onAppear {
            withAnimation(.spring(response: 0.55, dampingFraction: 0.72)) {
                scale = 1.0
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) {
                withAnimation(.easeOut(duration: 0.14)) { blinkY = 1.0 }
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.15) {
                onFinished()
            }
        }
    }
}

/// Full iOS Welcome + Login + 6-Step Sign-Up Onboarding (native PhotosPicker, zero "Choose a look", broad Home Hub & 2-col Interests).
struct KruzOnboardingAuthView: View {
    let palette: KruzPalette
    @State var stage: String
    let initialHub: String
    let onComplete: (_ name: String, _ handle: String, _ hub: String, _ avatarImage: UIImage?, _ isNewSignup: Bool) -> Void

    @State private var loginId = ""
    @State private var loginPw = ""
    @State private var loginShowPw = false

    @State private var fullName = ""
    @State private var selectedCountryCode = "NG"
    @State private var selectedDialCode = "+234"
    @State private var pendingContacts: [KruzHashedContactEntry] = []
    @State private var contactsSyncOn = true
    @State private var contactsAutoPrompted = false
    @State private var contactsBusy = false
    @State private var contactsStatus: String = ""
    @State private var phoneNumber = ""
    @State private var optionalEmail = ""
    @State private var dobMonthIdx = 2
    @State private var dobDay = 14
    @State private var dobYear = 2004
    @State private var selectedGender = ""
    private let dobMonths = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]

    private func isLeapYear(_ y: Int) -> Bool {
        (y % 4 == 0 && y % 100 != 0) || (y % 400 == 0)
    }

    private func daysInMonth(monthIdx: Int, year: Int) -> Int {
        switch monthIdx {
        case 1: return isLeapYear(year) ? 29 : 28
        case 3, 5, 8, 10: return 30
        default: return 31
        }
    }

    private var exactAge: Int {
        let comps = Calendar.current.dateComponents([.year, .month, .day], from: Date())
        let cy = comps.year ?? 2026
        let cm = (comps.month ?? 1) - 1
        let cd = comps.day ?? 1
        var age = cy - dobYear
        if cm < dobMonthIdx || (cm == dobMonthIdx && cd < dobDay) { age -= 1 }
        return max(13, min(99, age))
    }
    @State private var password = ""
    @State private var showPw = false
    @State private var handle = ""
    @State private var handleStatus = "idle" // idle | checking | available | taken | reserved | invalid | error
    @State private var handleError: String? = nil
    @State private var verifiedSuggestions: [String] = []
    @State private var suggestionsLoading = false
    @State private var justPickedHandle: String? = nil
    @State private var handleCheckTask: Task<Void, Never>? = nil
    @State private var pickedPhotoItem: PhotosPickerItem? = nil
    @State private var pickedAvatarImage: UIImage? = nil
    @State private var selectedHub = "Lagos"
    @State private var hubFilter = "All"
    @State private var hubQuery = ""
    @State private var selectedInterests: Set<String> = []
    @State private var joinedSquads: Set<String> = []
    @State private var followedCreators: Set<String> = []
    @State private var suggestedSquads: [(slug: String, name: String, members: Int)] = []
    @State private var suggestedCreators: [(handle: String, name: String, avatarUrl: String?, campus: String, isSquare: Bool)] = []
    @State private var suggestionsLoadingStep6 = false

    @State private var authError: String? = nil
    @State private var authBusy = false
    private let brandOrange = Color(red: 1.0, green: 0.310, blue: 0.016)
    private let hubs: [(String, String, String, String, String)] = {
        var base: [(String, String, String, String, String)] = [
            ("Lagos", "City", "city", "LG", ""),
            ("Abuja", "City", "city", "AB", ""),
            ("Port Harcourt", "City", "city", "PH", ""),
            ("Ibadan", "City", "city", "IB", ""),
            ("Enugu", "Enugu State", "city", "EN", ""),
            ("Diaspora", "Community", "community", "NG", ""),
        ]
        for c in NIGERIAN_UNIVERSITIES where c.code.uppercased() != "ALL" {
            let clean = c.code.uppercased().filter { $0.isLetter || $0.isNumber }
            let mono = String(clean.prefix(2)).isEmpty ? "NG" : String(clean.prefix(2))
            base.append((c.code, "\(c.fullName) · \(c.city)", c.institutionType, mono, c.logoUrl))
        }
        return base
    }()

    private let interestGroups: [(String, [(String, String, String)])] = [
        ("Trending & Local", [("Trending NG", "Top talk right now", "chart.line.uptrend.xyaxis"), ("Campus Life", "Schools & gists", "graduationcap")]),
        ("Culture & Vibes", [("Afrobeats", "Music & live sets", "music.note"), ("Memes", "Daily laughs", "face.smiling"), ("Nightlife", "Events & spots", "moon"), ("Film & TV", "Reviews & clips", "play.circle")]),
        ("Tech & Money", [("Tech & AI", "Apps & gadgets", "cpu"), ("Startups", "Founders & builds", "lightbulb"), ("Business", "Markets & deals", "chart.bar"), ("Gaming", "Clips & streams", "bolt")]),
        ("Lifestyle & Sports", [("Sports", "Match talk & clips", "flame"), ("Style", "Fits & drops", "paintbrush"), ("Photography", "Frames & edits", "camera"), ("Food", "Spots & recipes", "mappin")]),
    ]

    var body: some View {
        ZStack {
            (stage == "welcome" ? Color.black : palette.bgCanvas).ignoresSafeArea()

            switch stage {
            case "welcome":
                KruzWelcomeView(
                    onGetStarted: { withAnimation(.easeInOut(duration: 0.2)) { stage = "signup_1" } },
                    onLogin: { withAnimation(.easeInOut(duration: 0.2)) { stage = "login" } }
                )
            case "login":
                loginView
default:
                let step = Int(stage.replacingOccurrences(of: "signup_", with: "")) ?? 1
                signupScaffold(step: step)
            }
        }
        .onAppear { selectedHub = initialHub.isEmpty ? "Lagos" : initialHub }
        .onChange(of: pickedPhotoItem) { newItem in
            Task {
                if let data = try? await newItem?.loadTransferable(type: Data.self),
                   let img = UIImage(data: data) {
                    await MainActor.run { pickedAvatarImage = img }
                }
            }
        }
    }

    private var loginView: some View {
        VStack(alignment: .leading, spacing: 0) {
            ZStack {
                HStack {
                    Button { stage = "welcome" } label: {
                        Image(systemName: "arrow.left")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .frame(width: 36, height: 36)
                            .background(Circle().fill(palette.bgCard))
                    }
                    Spacer()
                }
                KruzLogoMark(size: 34)
            }
            .frame(height: 52)

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 14) {
                    Text("Welcome back").font(.system(size: 28, weight: .heavy)).foregroundColor(palette.inkPrimary).padding(.top, 20)
                    Text("Pick up right where you left off.").font(.system(size: 14)).foregroundColor(palette.inkMuted).padding(.bottom, 10)

                    TextField("Email, phone, or @username", text: $loginId)
                        .padding(.horizontal, 15).frame(height: 52)
                        .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle).overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.borderHairline, lineWidth: 1)))

                    HStack {
                        Group {
                            if loginShowPw { TextField("Password", text: $loginPw) }
                            else { SecureField("Password", text: $loginPw) }
                        }
                        Button { loginShowPw.toggle() } label: {
                            Image(systemName: loginShowPw ? "eye.slash" : "eye").foregroundColor(palette.inkMuted)
                        }
                    }
                    .padding(.horizontal, 15).frame(height: 52)
                    .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle).overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.borderHairline, lineWidth: 1)))

                    if let err = authError {
                        Text(err).font(.system(size: 12.5, weight: .medium)).foregroundColor(brandOrange)
                    }

                    Button {
                        guard !authBusy else { return }
                        let rawId = loginId.trimmingCharacters(in: .whitespacesAndNewlines)
                        let isPhone = KruzContactsManager.looksLikePhoneNumber(rawId)
                        guard (isPhone || rawId.contains("@")), loginPw.count >= 6 else {
                            authError = "Enter your email or phone number and 6+ character password."
                            return
                        }
                        authBusy = true
                        authError = nil
                        Task {
                            let res: Result<[String: Any], Error>
                            if isPhone {
                                res = await KruzBackendClient.shared.signInWithPhone(phone: rawId, dialCode: selectedDialCode, password: loginPw)
                            } else {
                                res = await KruzBackendClient.shared.signIn(email: rawId, password: loginPw)
                            }
                            await MainActor.run {
                                authBusy = false
                                switch res {
                                case .failure(let e):
                                    authError = KruzErrorFormatter.friendly(error: e, fallback: "Incorrect login details.")
                                case .success:
                                    onComplete("Kruz User", rawId.components(separatedBy: "@").first ?? "kruz_user", selectedHub, nil, false)
                                }
                            }
                        }
                    } label: {
                        Text(authBusy ? "Signing in..." : "Log in").font(.system(size: 15.5, weight: .heavy)).foregroundColor(palette.bgCanvas)
                            .frame(maxWidth: .infinity).frame(height: 52).background(Capsule().fill(palette.inkPrimary))
                    }
                    .padding(.top, 8)
                }
            }
            Spacer()
            HStack {
                Spacer()
                Text("Don't have an account?").foregroundColor(palette.inkMuted)
                Button("Sign up") { stage = "signup_1" }.foregroundColor(brandOrange).fontWeight(.bold)
                Spacer()
            }
            .font(.system(size: 13.5)).padding(.vertical, 14)
        }
        .padding(.horizontal, 22)
    }

    private func signupScaffold(step: Int) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                Button { stage = step <= 1 ? "welcome" : "signup_\(step - 1)" } label: {
                    Image(systemName: "arrow.left").font(.system(size: 16, weight: .bold)).foregroundColor(palette.inkPrimary)
                        .frame(width: 36, height: 36).background(Circle().fill(palette.bgCard))
                }
                HStack(spacing: 5) {
                    ForEach(1...6, id: \.self) { i in
                        Capsule().fill(i <= step ? brandOrange : palette.borderHairline).frame(height: 3)
                    }
                }
                if step >= 4 && step <= 5 {
                    Button("Skip") {
                        stage = "signup_\(step + 1)"
                    }
                    .font(.system(size: 13.5, weight: .semibold)).foregroundColor(palette.inkMuted)
                }
            }
            .frame(height: 48)

            switch step {
            case 1:
                VStack(alignment: .leading, spacing: 14) {
                    Text("Create your account").font(.system(size: 27, weight: .heavy)).foregroundColor(palette.inkPrimary)
                    HStack {
                        TextField("Full name", text: Binding(
                            get: { fullName },
                            set: { fullName = String($0.prefix(50)) }
                        ))
                        Text("\(fullName.count)/16")
                            .font(.system(size: 11.5, weight: .medium))
                            .foregroundColor(palette.inkMuted)
                    }
                    .padding(.horizontal, 15).frame(height: 52).background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                    HStack {
                        Text("Phone number").font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                        Spacer()
                        let phoneOk = KruzContactsManager.normalizePhoneE164(phoneNumber, defaultDialCode: selectedDialCode) != nil
                        Text("Required").font(.system(size: 11.5, weight: .semibold)).foregroundColor(phoneOk ? Color(hex: 0x10B981) : brandOrange)
                    }
                    HStack(spacing: 8) {
                        Menu {
                            ForEach(KruzContactsManager.countryDialCodes) { cc in
                                Button(cc.label) {
                                    selectedCountryCode = cc.code
                                    selectedDialCode = cc.dial
                                }
                            }
                        } label: {
                            Text("\(selectedCountryCode) \(selectedDialCode)")
                                .font(.system(size: 13.5, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                                .padding(.horizontal, 12)
                                .frame(height: 52)
                                .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                        }
                        TextField("803 123 4567", text: $phoneNumber)
                            .padding(.horizontal, 15)
                            .frame(height: 52)
                            .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                    }
                    HStack {
                        Text("Email address").font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                        Spacer()
                        let curEmail = optionalEmail.trimmingCharacters(in: .whitespacesAndNewlines)
                        let curEmailOk = !curEmail.isEmpty && curEmail.contains("@") && curEmail.contains(".")
                        Text("Required").font(.system(size: 11.5, weight: .semibold)).foregroundColor(curEmailOk ? palette.emerald : brandOrange)
                    }
                    TextField("Email address", text: $optionalEmail)
                        .padding(.horizontal, 15).frame(height: 52).background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                    Text("Your phone number and email are required to create your account. Your phone number is never shown publicly.")
                        .font(.system(size: 12))
                        .foregroundColor(palette.inkMuted)
                    HStack {
                        Text("Date of birth").font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                        Spacer()
                        Text("\(exactAge) years old").font(.system(size: 12, weight: .bold)).foregroundColor(brandOrange)
                            .padding(.horizontal, 10).padding(.vertical, 4).background(Capsule().fill(brandOrange.opacity(0.14)))
                    }
                    let maxDay = daysInMonth(monthIdx: dobMonthIdx, year: dobYear)
                    HStack(spacing: 8) {
                        Menu {
                            ForEach(0..<dobMonths.count, id: \.self) { idx in
                                Button(dobMonths[idx]) {
                                    dobMonthIdx = idx
                                    dobDay = min(dobDay, daysInMonth(monthIdx: idx, year: dobYear))
                                }
                            }
                        } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Month").font(.system(size: 10.5)).foregroundColor(palette.inkMuted)
                                Text(dobMonths[dobMonthIdx]).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 12).frame(height: 54)
                            .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                        }
                        Menu {
                            ForEach(1...maxDay, id: \.self) { d in
                                Button("\(d)") { dobDay = d }
                            }
                        } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Day").font(.system(size: 10.5)).foregroundColor(palette.inkMuted)
                                Text("\(min(dobDay, maxDay))").font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 12).frame(height: 54)
                            .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                        }
                        Menu {
                            ForEach((1970...2012).reversed(), id: \.self) { y in
                                Button(String(y)) {
                                    dobYear = y
                                    dobDay = min(dobDay, daysInMonth(monthIdx: dobMonthIdx, year: y))
                                }
                            }
                        } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Year").font(.system(size: 10.5)).foregroundColor(palette.inkMuted)
                                Text(String(dobYear)).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 12).frame(height: 54)
                            .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                        }
                    }
                    VStack(alignment: .leading, spacing: 10) {
                        HStack {
                            Text("Gender").font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                            Spacer()
                            Text("Required").font(.system(size: 11.5, weight: .semibold)).foregroundColor(selectedGender.isEmpty ? palette.inkMuted : brandOrange)
                        }
                        let options: [(String, String)] = [
                            ("female", "Female"),
                            ("male", "Male"),
                            ("non_binary", "Non-binary"),
                            ("prefer_not_to_say", "Prefer not to say"),
                        ]
                        LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                            ForEach(options, id: \.0) { opt in
                                let active = selectedGender == opt.0
                                Button {
                                    selectedGender = opt.0
                                } label: {
                                    Text(opt.1)
                                        .font(.system(size: 13.5, weight: active ? .bold : .semibold))
                                        .foregroundColor(active ? brandOrange : palette.inkPrimary)
                                        .frame(maxWidth: .infinity).frame(height: 46)
                                        .background(RoundedRectangle(cornerRadius: 14).fill(active ? brandOrange.opacity(0.14) : palette.bgSubtle))
                                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(active ? brandOrange : Color.clear, lineWidth: 1.5))
                                }
                            }
                        }
                    }
                    .padding(.top, 6)
                    Spacer()
                    Text("By continuing, you agree to Kruz's [Terms](https://kruzsocial.xyz/terms) and [Privacy Policy](https://kruzsocial.xyz/privacy).")
                        .font(.system(size: 12))
                        .foregroundColor(palette.inkMuted)
                        .tint(brandOrange)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity)
                        .padding(.bottom, 4)
                    let cleanOptEmail = optionalEmail.trimmingCharacters(in: .whitespacesAndNewlines)
                    let phoneOk = KruzContactsManager.normalizePhoneE164(phoneNumber, defaultDialCode: selectedDialCode) != nil
                    let emailOk = !cleanOptEmail.isEmpty && cleanOptEmail.contains("@") && cleanOptEmail.contains(".")
                    nextButton("Next", enabled: !fullName.trimmingCharacters(in: .whitespaces).isEmpty && phoneOk && emailOk && !selectedGender.isEmpty) { stage = "signup_2" }
                }
            case 2:
                VStack(alignment: .leading, spacing: 14) {
                    Text("You'll need a password").font(.system(size: 27, weight: .heavy)).foregroundColor(palette.inkPrimary)
                    HStack {
                        Group {
                            if showPw { TextField("Create password", text: $password) }
                            else { SecureField("Create password", text: $password) }
                        }
                        Button { showPw.toggle() } label: { Image(systemName: showPw ? "eye.slash" : "eye").foregroundColor(palette.inkMuted) }
                    }
                    .padding(.horizontal, 15).frame(height: 52).background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                    Spacer()
                    nextButton("Next") { stage = "signup_3" }
                }
            case 3:
                VStack(alignment: .leading, spacing: 18) {
                    Text("What should we call you?").font(.system(size: 27, weight: .heavy)).foregroundColor(palette.inkPrimary)
                    HStack(spacing: 14) {
                        PhotosPicker(selection: $pickedPhotoItem, matching: .images) {
                            ZStack(alignment: .bottomTrailing) {
                                if let img = pickedAvatarImage {
                                    Image(uiImage: img).resizable().scaledToFill().frame(width: 64, height: 64).clipShape(Circle())
                                } else {
                                    Circle().fill(Color(red: 0.18, green: 0.20, blue: 0.23)).frame(width: 64, height: 64)
                                        .overlay(Text(String((fullName.isEmpty ? "K" : fullName).prefix(2)).uppercased()).font(.system(size: 20, weight: .bold)).foregroundColor(.white))
                                }
                                Circle().fill(brandOrange).frame(width: 24, height: 24)
                                    .overlay(Image(systemName: "camera.fill").font(.system(size: 10)).foregroundColor(.white))
                            }
                        }
                        VStack(alignment: .leading, spacing: 4) {
                            Text(fullName.isEmpty ? "Your name" : fullName).font(.system(size: 16, weight: .heavy)).foregroundColor(palette.inkPrimary)
                            Text("@\(handle)").font(.system(size: 13)).foregroundColor(palette.inkMuted)
                            HStack(spacing: 10) {
                                PhotosPicker(selection: $pickedPhotoItem, matching: .images) {
                                    Label(pickedAvatarImage == nil ? "Add photo" : "Change", systemImage: "camera.fill")
                                        .font(.system(size: 11.5, weight: .bold)).foregroundColor(brandOrange)
                                        .padding(.horizontal, 11).padding(.vertical, 5).background(Capsule().fill(brandOrange.opacity(0.14)))
                                }
                                if pickedAvatarImage != nil {
                                    Button("Remove") { pickedAvatarImage = nil; pickedPhotoItem = nil }
                                        .font(.system(size: 12, weight: .semibold)).foregroundColor(palette.inkMuted)
                                }
                            }
                        }
                        Spacer()
                    }
                    .padding(14).background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle).overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.borderHairline, lineWidth: 1)))

                    HStack(spacing: 8) {
                        Text("@").font(.system(size: 17, weight: .heavy)).foregroundColor(brandOrange)
                        TextField("username", text: $handle)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .onChange(of: handle) { _, newValue in
                                let clean = String(newValue.replacingOccurrences(of: "\n", with: "").replacingOccurrences(of: "\r", with: "").prefix(24))
                                if clean != newValue { handle = clean; return }
                                let v = KruzBackendClient.KruzHandleValidator.validate(clean)
                                if v.valid && justPickedHandle == v.handle {
                                    justPickedHandle = nil
                                    handleStatus = "available"
                                    handleError = nil
                                    return
                                }
                                scheduleHandleCheck(clean)
                            }
                        if handleStatus == "checking" {
                            ProgressView().controlSize(.small)
                        } else if (handleStatus == "available" || handleStatus == "reserved_for_you") && KruzBackendClient.KruzHandleValidator.validate(handle).valid {
                            Circle().fill(Color(red: 0.06, green: 0.73, blue: 0.51)).frame(width: 20, height: 20)
                                .overlay(Image(systemName: "checkmark").font(.system(size: 10, weight: .bold)).foregroundColor(.white))
                        } else if ["taken", "waitlist_reserved", "public_figure_reserved", "reserved", "invalid"].contains(handleStatus) {
                            Circle().fill(Color.red).frame(width: 20, height: 20)
                                .overlay(Image(systemName: "xmark").font(.system(size: 9, weight: .bold)).foregroundColor(.white))
                        }
                    }
                    .padding(.horizontal, 15).frame(height: 52).background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))

                    if !handle.isEmpty && handleStatus != "idle" {
                        let statusColor: Color = {
                            switch handleStatus {
                            case "available", "reserved_for_you": return Color(red: 0.06, green: 0.73, blue: 0.51)
                            case "checking": return palette.inkMuted
                            case "error": return brandOrange
                            default: return Color.red
                            }
                        }()
                        let statusText: String = {
                            switch handleStatus {
                            case "checking": return "Checking @\(handle)..."
                            case "reserved_for_you": return "@\(handle) is reserved for you on the waitlist!"
                            case "public_figure_reserved": return "@\(handle) is reserved for a notable public figure or brand. Contact verification to claim it."
                            case "waitlist_reserved": return "@\(handle) has been reserved on the waitlist. Please choose another."
                            case "taken": return "@\(handle) has already been used. Please choose another."
                            case "reserved": return "@\(handle) is reserved by Kruz. Pick another username."
                            case "invalid": return handleError ?? "Only letters, numbers, and underscores (_) are allowed — no spaces or signs."
                            case "error": return "Couldn't check username · Tap to retry"
                            default: return "@\(handle) is available"
                            }
                        }()
                        Text(statusText)
                            .font(.system(size: 12.5, weight: .semibold))
                            .foregroundColor(statusColor)
                            .onTapGesture {
                                if handleStatus == "error" {
                                    scheduleHandleCheck(handle)
                                    loadHandleSuggestions(base: handle.isEmpty ? fullName : handle, exclude: nil)
                                }
                            }
                    }

                    VStack(alignment: .leading, spacing: 8) {
                        HStack(spacing: 8) {
                            Text("Available suggestions").font(.system(size: 12, weight: .semibold)).foregroundColor(palette.inkMuted)
                            if suggestionsLoading { ProgressView().controlSize(.mini) }
                        }
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(verifiedSuggestions, id: \.self) { s in
                                    Button {
                                        justPickedHandle = s
                                        handle = s
                                        handleStatus = "available"
                                    } label: {
                                        Text("@\(s)")
                                            .font(.system(size: 12.5, weight: .semibold))
                                            .lineLimit(1)
                                            .fixedSize(horizontal: true, vertical: false)
                                            .foregroundColor(handle == s ? palette.bgCanvas : palette.inkPrimary)
                                            .padding(.horizontal, 13)
                                            .padding(.vertical, 7)
                                            .background(Capsule().fill(handle == s ? palette.inkPrimary : palette.bgSubtle))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                    .onAppear {
                        if verifiedSuggestions.isEmpty {
                            loadHandleSuggestions(base: fullName.isEmpty ? "kruz" : fullName, exclude: nil)
                        }
                    }
                    Spacer()
                    nextButton("Next", enabled: KruzBackendClient.KruzHandleValidator.validate(handle).valid && (handleStatus == "available" || handleStatus == "reserved_for_you")) { stage = "signup_4" }
                }
            case 4:
                VStack(alignment: .leading, spacing: 12) {
                    Text("Pick your home hub").font(.system(size: 27, weight: .heavy)).foregroundColor(palette.inkPrimary)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(["All", "Cities", "Universities", "Polytechnics", "Colleges"], id: \.self) { t in
                                Button(t) { hubFilter = t }
                                    .font(.system(size: 12.5, weight: .bold))
                                    .foregroundColor(hubFilter == t ? palette.bgCanvas : palette.inkSecondary)
                                    .padding(.horizontal, 14).padding(.vertical, 7)
                                    .background(Capsule().fill(hubFilter == t ? palette.inkPrimary : palette.bgSubtle))
                            }
                        }
                    }
                    ScrollView(showsIndicators: false) {
                        LazyVStack(spacing: 0) {
                            ForEach(hubs.filter { item in
                                let kindOk: Bool
                                switch hubFilter {
                                case "Cities": kindOk = (item.2 == "city" || item.2 == "community")
                                case "Universities": kindOk = (item.2 == "University")
                                case "Polytechnics": kindOk = (item.2 == "Polytechnic")
                                case "Colleges": kindOk = (item.2 == "College")
                    default: kindOk = true
                                }
                                let qOk = hubQuery.isEmpty
                                    || item.0.localizedCaseInsensitiveContains(hubQuery)
                                    || item.1.localizedCaseInsensitiveContains(hubQuery)
                                return kindOk && qOk
                            }, id: \.0) { h in
                                Button { selectedHub = h.0 } label: {
                                    HStack(spacing: 12) {
                                        if let logoURL = URL(string: h.4), !h.4.isEmpty {
                                            AsyncImage(url: logoURL) { phase in
                                                switch phase {
                                                case .success(let image):
                                                    image.resizable().scaledToFit().padding(3)
                                    default:
                                                    Text(h.3).font(.system(size: 12.5, weight: .heavy)).foregroundColor(Color(white: 0.35))
                                                }
                                            }
                                            .frame(width: 38, height: 38)
                                            .background(RoundedRectangle(cornerRadius: 11).fill(Color.white))
                                            .overlay(RoundedRectangle(cornerRadius: 11).stroke(palette.borderHairline, lineWidth: 1))
                                            .clipShape(RoundedRectangle(cornerRadius: 11))
                                        } else {
                                            RoundedRectangle(cornerRadius: 11).fill(brandOrange).frame(width: 38, height: 38)
                                                .overlay(Text(h.3).font(.system(size: 12.5, weight: .heavy)).foregroundColor(.white))
                                        }
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(h.0).font(.system(size: 15, weight: .bold)).foregroundColor(palette.inkPrimary)
                                            Text(h.1).font(.system(size: 12.5)).foregroundColor(palette.inkMuted).lineLimit(1)
                                        }
                                        Spacer()
                                        if selectedHub == h.0 {
                                            Image(systemName: "checkmark.circle.fill").foregroundColor(brandOrange).font(.system(size: 20))
                                        }
                                    }
                                    .padding(.vertical, 11)
                                }
                                Divider().overlay(palette.borderHairline)
                            }
                        }
                    }
                    nextButton("Continue with \(selectedHub)") { stage = "signup_5" }
                }
            case 5:
                VStack(alignment: .leading, spacing: 12) {
                    HStack(alignment: .top) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("What do you want to see?").font(.system(size: 25, weight: .heavy)).foregroundColor(palette.inkPrimary)
                            Text("Pick at least 3 to shape your feed.").font(.system(size: 13.5)).foregroundColor(palette.inkMuted)
                        }
                        Spacer()
                        Text("\(selectedInterests.count) picked").font(.system(size: 12, weight: .bold)).foregroundColor(brandOrange)
                            .padding(.horizontal, 10).padding(.vertical, 5).background(Capsule().fill(brandOrange.opacity(0.14)))
                    }
                    ScrollView(showsIndicators: false) {
                        VStack(alignment: .leading, spacing: 14) {
                            ForEach(interestGroups, id: \.0) { group in
                                Text(group.0).font(.system(size: 12, weight: .bold)).foregroundColor(palette.inkSecondary)
                                LazyVGrid(columns: [GridItem(.flexible(), spacing: 9), GridItem(.flexible(), spacing: 9)], spacing: 9) {
                                    ForEach(group.1, id: \.0) { tile in
                                        let sel = selectedInterests.contains(tile.0)
                                        Button {
                                            if sel { selectedInterests.remove(tile.0) } else { selectedInterests.insert(tile.0) }
                                        } label: {
                                            VStack(alignment: .leading, spacing: 8) {
                                                HStack {
                                                    Image(systemName: tile.2).font(.system(size: 14)).foregroundColor(sel ? brandOrange : palette.inkSecondary)
                                                        .frame(width: 28, height: 28).background(RoundedRectangle(cornerRadius: 8).fill(sel ? brandOrange.opacity(0.16) : palette.bgCard))
                                                    Spacer()
                                                    Image(systemName: sel ? "checkmark.circle.fill" : "circle").foregroundColor(sel ? brandOrange : palette.borderHairline)
                                                }
                                                Text(tile.0).font(.system(size: 13.5, weight: .bold)).foregroundColor(palette.inkPrimary).lineLimit(1)
                                                Text(tile.1).font(.system(size: 11)).foregroundColor(palette.inkMuted).lineLimit(1)
                                            }
                                            .padding(12)
                                            .background(RoundedRectangle(cornerRadius: 16).fill(sel ? brandOrange.opacity(0.08) : palette.bgSubtle).overlay(RoundedRectangle(cornerRadius: 16).stroke(sel ? brandOrange : palette.borderHairline, lineWidth: sel ? 1.5 : 1)))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    nextButton("Continue") { stage = "signup_6" }
                }
            case 6:
                VStack(alignment: .leading, spacing: 16) {
                    Text("Find friends from your contacts")
                        .font(.system(size: 26, weight: .heavy))
                        .foregroundColor(palette.inkPrimary)
                    Text("Get notified right away when someone you know joins Kruz — using the exact name you saved them under.")
                        .font(.system(size: 14.5))
                        .foregroundColor(palette.inkSecondary)
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Private by design")
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                        Text("Phone numbers are hashed privately on your device before syncing. Your address book is never shown publicly, and you can delete synced contacts anytime in Settings.")
                            .font(.system(size: 12.5))
                            .foregroundColor(palette.inkMuted)
                    }
                    .padding(14)
                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                    Toggle(isOn: $contactsSyncOn) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Sync contacts automatically")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                            Text(contactsSyncOn ? "On · finds friends and notifies you when they join" : "Off · you can turn this on anytime in Settings")
                                .font(.system(size: 12))
                                .foregroundColor(palette.inkMuted)
                        }
                    }
                    .tint(brandOrange)
                    .padding(14)
                    .background(RoundedRectangle(cornerRadius: 16).fill(palette.bgSubtle))
                    .onChange(of: contactsSyncOn) { next in
                        KruzContactsManager.setContactsSyncEnabled(next)
                    }
                    if !contactsStatus.isEmpty {
                        Text(contactsStatus)
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(pendingContacts.isEmpty ? palette.inkSecondary : Color(hex: 0x10B981))
                    }
                    Spacer()
                    if pendingContacts.isEmpty {
                        nextButton(contactsBusy ? "Reading contacts..." : "Allow contacts access", enabled: !contactsBusy) {
                            contactsSyncOn = true
                            KruzContactsManager.setContactsSyncEnabled(true)
                            contactsBusy = true
                            Task {
                                let res = await KruzContactsManager.requestAccessAndReadContacts(defaultDialCode: selectedDialCode)
                                await MainActor.run {
                                    contactsBusy = false
                                    if res.granted {
                                        pendingContacts = res.entries
                                        contactsStatus = res.entries.isEmpty
                                            ? "No phone contacts found on this device."
                                            : "\(res.entries.count) contacts ready. We'll notify you when friends join!"
                                    } else {
                                        contactsStatus = "No problem — you can sync contacts later in Settings."
                                    }
                                }
                            }
                        }
                        Button("Continue without contacts") {
                            KruzContactsManager.setContactsSyncEnabled(contactsSyncOn)
                            stage = "signup_7"
                        }
                            .font(.system(size: 13.5, weight: .semibold))
                            .foregroundColor(palette.inkMuted)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 8)
                    } else {
                        nextButton("Continue") {
                            KruzContactsManager.setContactsSyncEnabled(contactsSyncOn)
                            stage = "signup_7"
                        }
                    }
                }
                .onAppear {
                    if contactsSyncOn && !contactsAutoPrompted {
                        contactsAutoPrompted = true
                        contactsBusy = true
                        Task {
                            let res = await KruzContactsManager.requestAccessAndReadContacts(defaultDialCode: selectedDialCode)
                            await MainActor.run {
                                contactsBusy = false
                                if res.granted {
                                    pendingContacts = res.entries
                                    contactsStatus = res.entries.isEmpty
                                        ? "No phone contacts found on this device."
                                        : "\(res.entries.count) contacts ready. We'll notify you when friends join!"
                                } else {
                                    contactsStatus = "No problem — you can sync contacts later in Settings."
                                }
                            }
                        }
                    }
                }
            default:
                VStack(alignment: .leading, spacing: 14) {
                    Text("Start with a few favorites").font(.system(size: 26, weight: .heavy)).foregroundColor(palette.inkPrimary)
                    ScrollView(showsIndicators: false) {
                        VStack(alignment: .leading, spacing: 12) {
                            if suggestionsLoadingStep6 {
                                HStack(spacing: 8) {
                                    ProgressView().controlSize(.small)
                                    Text("Loading campus favorites...")
                                        .font(.system(size: 13))
                                        .foregroundColor(palette.inkMuted)
                                }
                                .padding(.vertical, 12)
                            }
                            if !suggestedSquads.isEmpty {
                                Text("SQUADS")
                                    .font(.system(size: 11.5, weight: .bold))
                                    .foregroundColor(palette.inkMuted)
                                ForEach(suggestedSquads, id: \.slug) { sq in
                                    let joined = joinedSquads.contains(sq.slug)
                                    HStack {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(sq.name).font(.system(size: 14.5, weight: .bold)).foregroundColor(palette.inkPrimary)
                                            Text("\(sq.slug) · \(sq.members) members").font(.system(size: 12)).foregroundColor(palette.inkMuted)
                                        }
                                        Spacer()
                                        Button {
                                            if joined { joinedSquads.remove(sq.slug) } else { joinedSquads.insert(sq.slug) }
                                        } label: {
                                            Text(joined ? "Joined" : "Join")
                                                .font(.system(size: 12.5, weight: .bold))
                                                .foregroundColor(joined ? palette.inkPrimary : palette.btnSolidInk)
                                                .padding(.horizontal, 14).padding(.vertical, 6)
                                                .background(Capsule().fill(joined ? palette.bgCard : palette.btnSolidBg))
                                        }
                                        .buttonStyle(.plain)
                                    }
                                    .padding(12)
                                    .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                                }
                            }
                            if !suggestedCreators.isEmpty {
                                Text("CREATORS")
                                    .font(.system(size: 11.5, weight: .bold))
                                    .foregroundColor(palette.inkMuted)
                                    .padding(.top, 4)
                                ForEach(suggestedCreators, id: \.handle) { cr in
                                    let followed = followedCreators.contains(cr.handle)
                                    HStack(spacing: 10) {
                                        KruzAvatar(initials: String(cr.name.prefix(2)).uppercased(), colorHex: 0x2E323B, avatarUrl: cr.avatarUrl, size: 36, isSquare: cr.isSquare)
                                        VStack(alignment: .leading, spacing: 1) {
                                            Text(cr.name).font(.system(size: 14, weight: .bold)).foregroundColor(palette.inkPrimary)
                                            Text("@\(cr.handle) · \(cr.campus)").font(.system(size: 12)).foregroundColor(palette.inkMuted)
                                        }
                                        Spacer()
                                        Button {
                                            if followed { followedCreators.remove(cr.handle) } else { followedCreators.insert(cr.handle) }
                                        } label: {
                                            Text(followed ? "Following" : "Follow")
                                                .font(.system(size: 12.5, weight: .bold))
                                                .foregroundColor(followed ? palette.inkPrimary : palette.btnSolidInk)
                                                .padding(.horizontal, 14).padding(.vertical, 6)
                                                .background(Capsule().fill(followed ? palette.bgCard : palette.btnSolidBg))
                                        }
                                        .buttonStyle(.plain)
                                    }
                                    .padding(12)
                                    .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
                                }
                            }
                            if !suggestionsLoadingStep6 && suggestedSquads.isEmpty && suggestedCreators.isEmpty {
                                Text("Communities you join will appear here.")
                                    .font(.system(size: 13.5))
                                    .foregroundColor(palette.inkMuted)
                                    .padding(.vertical, 16)
                            }
                        }
                    }
                    .onAppear {
                        if suggestedSquads.isEmpty && suggestedCreators.isEmpty {
                            loadOnboardingSuggestions()
                        }
                    }
                    let needsFollow = !suggestedCreators.isEmpty && followedCreators.isEmpty
                    let canFinish = !authBusy && !suggestionsLoadingStep6 && !needsFollow
                    if let err = authError {
                        Text(err).font(.system(size: 12.5, weight: .medium)).foregroundColor(brandOrange)
                    } else if needsFollow {
                        Text("Follow at least 1 person to continue").font(.system(size: 12.5, weight: .semibold)).foregroundColor(brandOrange)
                    } else if !followedCreators.isEmpty {
                        Text("Following \(followedCreators.count) \(followedCreators.count == 1 ? "person" : "people")").font(.system(size: 12.5, weight: .semibold)).foregroundColor(Color(hex: 0x10B981))
                    }
                    nextButton(authBusy ? "Creating account..." : "Create account", enabled: canFinish) {
                        guard !authBusy else { return }
                        let cleanOptEmail = optionalEmail.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                        guard let normalizedPhone = KruzContactsManager.normalizePhoneE164(phoneNumber, defaultDialCode: selectedDialCode),
                              !fullName.trimmingCharacters(in: .whitespaces).isEmpty,
                              (!cleanOptEmail.isEmpty && cleanOptEmail.contains("@") && cleanOptEmail.contains(".")),
                              password.count >= 8 else {
                            authError = "Enter your name, valid phone number, valid email address, and 8+ character password."
                            return
                        }
                        if !suggestedCreators.isEmpty && followedCreators.isEmpty {
                            authError = "Follow at least 1 person to continue."
                            return
                        }
                        let handleVal = KruzBackendClient.KruzHandleValidator.validate(handle)
                        guard handleVal.valid, (handleStatus == "available" || handleStatus == "reserved_for_you") else {
                            authError = handleVal.error ?? "Choose an available @username first."
                            stage = "signup_3"
                            return
                        }
                        let finalHandle = handleVal.handle
                        authBusy = true
                        authError = nil
                        Task {
                            let recheck = await KruzBackendClient.shared.checkHandleAvailability(finalHandle, email: cleanOptEmail, phoneE164: normalizedPhone)
                            if !recheck.available && recheck.reason != "error" {
                                await MainActor.run {
                                    handleStatus = recheck.reason
                                    handleError = recheck.reason == "invalid" ? recheck.message : nil
                                    if recheck.reason == "public_figure_reserved" {
                                        authError = "@\(finalHandle) is reserved for a notable public figure or brand. Contact verification to claim it."
                                    } else if recheck.reason == "waitlist_reserved" {
                                        authError = "@\(finalHandle) has been reserved on the waitlist. Please choose another."
                                    } else if recheck.reason == "reserved" {
                                        authError = "@\(finalHandle) is reserved by Kruz. Pick another username."
                                    } else if recheck.reason == "invalid" {
                                        authError = recheck.message ?? "Choose a valid username."
                                    } else {
                                        authError = "@\(finalHandle) has already been used. Pick one of the available suggestions."
                                    }
                                    authBusy = false
                                    stage = "signup_3"
                                }
                                return
                            }
                            let meta: [String: Any] = [
                                "handle": finalHandle,
                                "display_name": String(fullName.prefix(50)),
                                "campus": selectedHub,
                                "home_hub": selectedHub,
                                "gender": selectedGender,
                                "interests": Array(selectedInterests),
                            ]
                            let res = await KruzBackendClient.shared.signUpWithPhone(
                                phone: normalizedPhone,
                                dialCode: selectedDialCode,
                                countryCode: selectedCountryCode,
                                password: password,
                                email: cleanOptEmail,
                                metadata: meta
                            )
                            switch res {
                            case .failure(let e):
                                await MainActor.run {
                                    authBusy = false
                                    authError = KruzErrorFormatter.friendly(error: e, fallback: "Could not create account.")
                                }
                            case .success(let obj):
                                if (obj["access_token"] as? String)?.isEmpty == false {
                                    var avatarUrl: String? = nil
                                    #if canImport(UIKit)
                                    if let img = pickedAvatarImage, let jpeg = img.jpegData(compressionQuality: 0.85) {
                                        avatarUrl = await KruzBackendClient.shared.uploadMedia(folder: "avatars", fileName: "avatar.jpg", data: jpeg, contentType: "image/jpeg")
                                    }
                                    #endif
                                    let dobIso = String(format: "%04d-%02d-%02d", dobYear, dobMonthIdx + 1, min(dobDay, daysInMonth(monthIdx: dobMonthIdx, year: dobYear)))
                                    _ = await KruzBackendClient.shared.upsertProfile(
                                        handle: finalHandle,
                                        displayName: String(fullName.prefix(50)),
                                        campus: selectedHub,
                                        homeHub: selectedHub,
                                        interests: Array(selectedInterests),
                                        dobIso: dobIso,
                                        gender: selectedGender,
                                        avatarUrl: avatarUrl
                                    )
                                    _ = await KruzBackendClient.shared.registerUserPhone(phoneE164: normalizedPhone, countryCode: selectedCountryCode)
                                    KruzContactsManager.setContactsSyncEnabled(contactsSyncOn)
                                    if contactsSyncOn && !pendingContacts.isEmpty {
                                        _ = await KruzBackendClient.shared.syncUserContacts(pendingContacts)
                                        KruzContactsManager.markSyncedNow()
                                    }
                                    for slug in joinedSquads {
                                        _ = await KruzBackendClient.shared.joinCommunity(slug: slug)
                                    }
                                    for cr in followedCreators {
                                        _ = await KruzBackendClient.shared.toggleFollow(handle: cr)
                                    }
                                    await MainActor.run {
                                        authBusy = false
                                        onComplete(String(fullName.prefix(50)), finalHandle, selectedHub, pickedAvatarImage, true)
                                    }
                                } else {
                                    await MainActor.run {
                                        authBusy = false
                                        authError = "Check your email to confirm your account, then log in."
                                        stage = "login"
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        .padding(.horizontal, 22)
        .padding(.bottom, 16)
    }

    private func scheduleHandleCheck(_ raw: String) {
        handleCheckTask?.cancel()
        if raw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            handleStatus = "idle"
            handleError = nil
            return
        }
        let v = KruzBackendClient.KruzHandleValidator.validate(raw)
        if !v.valid {
            handleStatus = "invalid"
            handleError = v.error
            return
        }
        let clean = v.handle
        handleStatus = "checking"
        handleError = nil
        handleCheckTask = Task {
            try? await Task.sleep(nanoseconds: 260_000_000)
            guard !Task.isCancelled else { return }
            let cleanEmail = optionalEmail.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            let normPhone = KruzContactsManager.normalizePhoneE164(phoneNumber, defaultDialCode: selectedDialCode)
            let res = await KruzBackendClient.shared.checkHandleAvailability(
                clean,
                email: cleanEmail.isEmpty ? nil : cleanEmail,
                phoneE164: normPhone
            )
            guard !Task.isCancelled else { return }
            await MainActor.run {
                handleStatus = res.reason
                handleError = res.reason == "invalid" ? res.message : nil
                if res.reason == "taken" || res.reason == "reserved" || res.reason == "waitlist_reserved" || res.reason == "public_figure_reserved" {
                    loadHandleSuggestions(base: clean, exclude: clean)
                }
            }
        }
    }

    private func loadOnboardingSuggestions() {
        suggestionsLoadingStep6 = true
        Task {
            let obj = await KruzBackendClient.shared.fetchOnboardingSuggestions(limitSquads: 8, limitCreators: 10)
            let squadsArr = (obj?["squads"] as? [[String: Any]]) ?? []
            let creatorsArr = (obj?["creators"] as? [[String: Any]]) ?? []
            let parsedSquads: [(String, String, Int)] = squadsArr.compactMap { s in
                guard let slug = s["slug"] as? String, !slug.isEmpty else { return nil }
                let name = (s["name"] as? String) ?? slug
                let members = (s["members_count"] as? Int) ?? 0
                return (slug, name, members)
            }
            let parsedCreators: [(String, String, String?, String, Bool)] = creatorsArr.compactMap { c in
                guard let h = c["handle"] as? String, !h.isEmpty else { return nil }
                let n = (c["display_name"] as? String) ?? h
                let av = c["avatar_url"] as? String
                let camp = (c["campus"] as? String) ?? "ALL"
                let tier = SubscriptionTier.parse(c["account_tier"] as? String)
                let shape = ((c["avatar_shape"] as? String) ?? (tier.isOrg ? "square" : "circle")).lowercased()
                return (h, n, av, camp, tier.isOrg && shape == "square")
            }
            await MainActor.run {
                suggestedSquads = parsedSquads
                suggestedCreators = parsedCreators
                suggestionsLoadingStep6 = false
            }
        }
    }

    private func loadHandleSuggestions(base: String, exclude: String?) {
        suggestionsLoading = true
        Task {
            let list = await KruzBackendClient.shared.suggestAvailableHandles(base: base, exclude: exclude, limit: 5)
            await MainActor.run {
                if let list { verifiedSuggestions = list }
                suggestionsLoading = false
            }
        }
    }

    private func nextButton(_ label: String, enabled: Bool = true, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label).font(.system(size: 15.5, weight: .heavy)).foregroundColor(palette.bgCanvas)
                .frame(maxWidth: .infinity).frame(height: 52).background(Capsule().fill(palette.inkPrimary))
                .opacity(enabled ? 1 : 0.38)
        }
        .disabled(!enabled)
    }
}

/// Crisp 1.05s Kruz mascot splash transition: scale settle, playful eye glance, natural blink, and smooth fade-out.
struct KruzSplashOverlay: View {
    let palette: KruzPalette
    let onFinished: () -> Void

    @State private var scale: CGFloat = 0.84
    @State private var eyeOffsetX: CGFloat = 0
    @State private var eyeBlinkY: CGFloat = 1
    @State private var overlayOpacity: Double = 1

    var body: some View {
        ZStack {
            palette.bgCanvas.ignoresSafeArea()
            KruzLogoMark(size: 86, eyeOffsetX: eyeOffsetX, eyeBlinkY: eyeBlinkY)
                .scaleEffect(scale)
        }
        .opacity(overlayOpacity)
        .onAppear {
            withAnimation(.easeInOut(duration: 0.30)) { scale = 1.06 }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.30) {
                withAnimation(.easeInOut(duration: 0.18)) { scale = 1.0 }
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.22) {
                withAnimation(.easeInOut(duration: 0.20)) { eyeOffsetX = -3.2 }
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.42) {
                withAnimation(.easeInOut(duration: 0.22)) { eyeOffsetX = 3.2 }
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.64) {
                withAnimation(.easeInOut(duration: 0.12)) { eyeOffsetX = 0 }
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.74) {
                withAnimation(.easeInOut(duration: 0.06)) { eyeBlinkY = 0.10 }
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.80) {
                withAnimation(.easeInOut(duration: 0.06)) { eyeBlinkY = 1.0 }
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.86) {
                withAnimation(.linear(duration: 0.18)) { overlayOpacity = 0 }
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.05) {
                onFinished()
            }
        }
    }
}
