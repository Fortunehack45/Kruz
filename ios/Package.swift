// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "KruzApp",
    platforms: [
        .iOS(.v17)
    ],
    products: [
        .library(name: "KruzApp", targets: ["KruzApp"]),
        .library(name: "KruzLiveActivities", targets: ["KruzLiveActivities"])
    ],
    targets: [
        .target(
            name: "KruzLiveActivities",
            path: "Sources/KruzLiveActivities"
        ),
        .target(
            name: "KruzApp",
            dependencies: ["KruzLiveActivities"],
            path: "Sources/KruzApp",
            resources: [
                .process("Resources")
            ]
        ),
        .testTarget(
            name: "KruzAppTests",
            dependencies: ["KruzApp", "KruzLiveActivities"],
            path: "Tests/KruzAppTests"
        )
    ]
)
