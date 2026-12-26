// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "KruzApp",
    platforms: [
        .iOS(.v17)
    ],
    products: [
        .library(name: "KruzApp", targets: ["KruzApp"])
    ],
    targets: [
        .target(
            name: "KruzApp",
            path: "Sources/KruzApp",
            resources: [
                .process("Resources")
            ]
        )
    ]
)
