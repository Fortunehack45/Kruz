import SwiftUI

/// Shape-exact Kruz Pulse & Squad skeleton cards for SwiftUI hydration states.
public struct PulsePostSkeletonView: View {
    public var withMedia: Bool = false
    @State private var pulse = false

    public init(withMedia: Bool = false) {
        self.withMedia = withMedia
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 11) {
                Circle().fill(Color(white: pulse ? 0.22 : 0.14)).frame(width: 38, height: 38)
                VStack(alignment: .leading, spacing: 6) {
                    Capsule().fill(Color(white: pulse ? 0.22 : 0.14)).frame(width: 120, height: 12)
                    Capsule().fill(Color(white: pulse ? 0.22 : 0.14)).frame(width: 82, height: 10)
                }
            }
            Capsule().fill(Color(white: pulse ? 0.22 : 0.14)).frame(height: 13)
            Capsule().fill(Color(white: pulse ? 0.22 : 0.14)).frame(width: 240, height: 13)
            if withMedia {
                RoundedRectangle(cornerRadius: 14)
                    .fill(Color(white: pulse ? 0.22 : 0.14))
                    .frame(height: 196)
            }
        }
        .padding(16)
        .background(Color(white: 0.085))
        .clipShape(RoundedRectangle(cornerRadius: 20))
        .padding(.horizontal, 14)
        .onAppear {
            withAnimation(.easeInOut(duration: 0.95).repeatForever(autoreverses: true)) {
                pulse = true
            }
        }
    }
}
