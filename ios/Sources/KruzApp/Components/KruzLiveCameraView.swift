import SwiftUI

#if canImport(AVFoundation) && canImport(UIKit)
import AVFoundation
import UIKit

final class KruzCameraPreviewController: UIViewController {
    private let session = AVCaptureSession()
    private var previewLayer: AVCaptureVideoPreviewLayer?
    var useFrontCamera: Bool = true {
        didSet {
            if oldValue != useFrontCamera { configureSession() }
        }
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor(red: 0.043, green: 0.047, blue: 0.059, alpha: 1)
        let status = AVCaptureDevice.authorizationStatus(for: .video)
        if status == .authorized {
            configureSession()
        } else if status == .notDetermined {
            AVCaptureDevice.requestAccess(for: .video) { [weak self] granted in
                if granted {
                    DispatchQueue.main.async { self?.configureSession() }
                }
            }
        }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        previewLayer?.frame = view.bounds
    }

    private func configureSession() {
        session.beginConfiguration()
        session.inputs.forEach { session.removeInput($0) }
        let position: AVCaptureDevice.Position = useFrontCamera ? .front : .back
        if let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: position),
           let input = try? AVCaptureDeviceInput(device: device),
           session.canAddInput(input) {
            session.addInput(input)
        }
        session.commitConfiguration()

        if previewLayer == nil {
            let layer = AVCaptureVideoPreviewLayer(session: session)
            layer.videoGravity = .resizeAspectFill
            layer.frame = view.bounds
            view.layer.addSublayer(layer)
            previewLayer = layer
        }
        if !session.isRunning {
            DispatchQueue.global(qos: .userInitiated).async { [weak self] in
                self?.session.startRunning()
            }
        }
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        if session.isRunning {
            DispatchQueue.global(qos: .utility).async { [weak self] in
                self?.session.stopRunning()
            }
        }
    }
}

struct KruzLiveCameraView: UIViewControllerRepresentable {
    var frontCamera: Bool = true

    func makeUIViewController(context: Context) -> KruzCameraPreviewController {
        let vc = KruzCameraPreviewController()
        vc.useFrontCamera = frontCamera
        return vc
    }

    func updateUIViewController(_ uiViewController: KruzCameraPreviewController, context: Context) {
        uiViewController.useFrontCamera = frontCamera
    }
}
#else
struct KruzLiveCameraView: View {
    var frontCamera: Bool = true
    var body: some View {
        Color(red: 0.06, green: 0.07, blue: 0.09)
    }
}
#endif
