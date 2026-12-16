@file:androidx.annotation.OptIn(androidx.camera.view.TransformExperimental::class)

package com.tangkinhcac.app.feature.library

import android.Manifest
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.RectF
import android.os.Bundle
import android.provider.Settings
import android.util.Size
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.camera.view.transform.CoordinateTransform
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.tangkinhcac.app.R
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class IsbnScannerDialog : BottomSheetDialogFragment(R.layout.dialog_isbn_scanner) {
    private var preview: PreviewView? = null
    private var controller: LifecycleCameraController? = null
    private var analyzer: IsbnFrameAnalyzer? = null
    private val consensus = IsbnScanConsensus()
    private var analysisExecutor: ExecutorService? = null
    private var isCameraReady = false
    private var isCameraBound = false
    private var hasCameraError = false
    private var hasRequestedPermission = false
    private var hasDeliveredResult = false
    private var pendingCode: String? = null
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { renderCamera() }
    private val settings =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { renderCamera() }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        hasRequestedPermission = savedInstanceState?.getBoolean("camera_permission_requested") ?: false
        pendingCode = savedInstanceState?.getString("pending_isbn")
        hasDeliveredResult = pendingCode != null
        view.findViewById<View>(R.id.isbn_scan_close).setOnClickListener {
            pendingCode = null
            dismiss()
        }
        view.findViewById<View>(R.id.isbn_scan_manual).setOnClickListener { deliverResult("") }
        preview =
            view.findViewById<PreviewView>(R.id.isbn_scan_camera).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FIT_CENTER
            }
        initializeCamera()
        if (!hasPermission() && !hasRequestedPermission) requestCamera()
    }

    private fun initializeCamera() {
        releaseCamera()
        hasCameraError = false
        val mainExecutor = ContextCompat.getMainExecutor(requireContext())
        val currentDetector = createDetector()
        val executor = Executors.newSingleThreadExecutor()
        analysisExecutor = executor
        val currentController = LifecycleCameraController(requireContext())
        controller = currentController
        currentController.apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
            imageAnalysisResolutionSelector =
                ResolutionSelector
                    .Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1920, 1080),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                        ),
                    ).build()
            isTapToFocusEnabled = true
            isPinchToZoomEnabled = true
            val frameAnalyzer =
                IsbnFrameAnalyzer(
                    currentDetector,
                    executor,
                    mainExecutor,
                    onFrame = { frame -> if (controller === currentController) onBarcodeFrame(frame) },
                    onError = {
                        if (controller === currentController && isCameraBound && isResumed) showCameraError()
                    },
                )
            analyzer = frameAnalyzer
            setImageAnalysisAnalyzer(executor, frameAnalyzer)
        }
        currentController.initializationFuture.addListener(
            {
                if (controller === currentController && this.view != null) {
                    try {
                        currentController.initializationFuture.get()
                        isCameraReady = true
                        renderCamera()
                    } catch (_: Exception) {
                        showCameraError()
                    }
                }
            },
            mainExecutor,
        )
    }

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            maxWidth = (640 * resources.displayMetrics.density).toInt()
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
            isDraggable = false
        }
        view?.layoutParams =
            view?.layoutParams?.apply {
                height = (resources.displayMetrics.heightPixels * 0.85f).toInt()
            }
    }

    override fun onResume() {
        super.onResume()
        if (pendingCode != null) {
            finishResult()
            return
        }
        renderCamera()
    }

    override fun onPause() {
        stopCamera()
        super.onPause()
    }

    override fun onCancel(dialog: DialogInterface) {
        pendingCode = null
        super.onCancel(dialog)
    }

    override fun onDestroyView() {
        view?.findViewById<ImageView>(R.id.isbn_scan_snapshot)?.apply {
            animate().withEndAction(null).cancel()
            setImageDrawable(null)
        }
        releaseCamera()
        preview = null
        super.onDestroyView()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("camera_permission_requested", hasRequestedPermission)
        pendingCode?.let { outState.putString("pending_isbn", it) }
        super.onSaveInstanceState(outState)
    }

    internal fun onBarcodeFrame(frame: IsbnFrameAnalyzer.Frame) {
        if (!isResumed || !isCameraBound || !hasPermission() || hasDeliveredResult) return
        view?.findViewById<TextView>(R.id.isbn_scan_feedback)?.setText(
            when {
                frame.codes.distinct().size > 1 -> R.string.isbn_scan_multiple
                frame.hasDetection -> R.string.isbn_scan_verifying
                else -> R.string.isbn_scan_reading
            },
        )
        consensus.observe(frame.codes, frame.timestampMs, frame.corroborated)?.let { animateResult(it, frame) }
    }

    private fun animateResult(
        code: String,
        frame: IsbnFrameAnalyzer.Frame,
    ) {
        val camera = preview ?: return deliverResult(code)
        val bitmap = camera.bitmap ?: return deliverResult(code)
        val snapshot = view?.findViewById<ImageView>(R.id.isbn_scan_snapshot) ?: return deliverResult(code)
        val bounds = frame.bounds?.let(::RectF)
        val target = camera.outputTransform
        if (bounds != null && frame.transform != null && target != null) {
            CoordinateTransform(frame.transform, target).mapRect(bounds)
        } else {
            bounds?.setEmpty()
        }
        hasDeliveredResult = true
        pendingCode = code
        snapshot.setImageBitmap(bitmap)
        snapshot.isVisible = true
        view?.findViewById<View>(R.id.isbn_scan_manual)?.isEnabled = false
        stopCamera()
        view?.findViewById<TextView>(R.id.isbn_scan_feedback)?.text = getString(R.string.isbn_scan_result, code)
        val visibleBounds =
            bounds?.takeIf {
                !it.isEmpty && it.intersect(0f, 0f, camera.width.toFloat(), camera.height.toFloat())
            }
        val centerX = visibleBounds?.centerX() ?: (camera.width / 2f)
        val centerY = visibleBounds?.centerY() ?: (camera.height / 2f)
        val zoom = visibleBounds?.let { (camera.width * 0.8f / it.width()).coerceIn(1.15f, 2.5f) } ?: 1.15f
        snapshot.pivotX = centerX
        snapshot.pivotY = centerY
        snapshot
            .animate()
            .scaleX(zoom)
            .scaleY(zoom)
            .translationX(camera.width / 2f - centerX)
            .translationY(camera.height / 2f - centerY)
            .setDuration(240L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { finishResult() }
            .start()
    }

    private fun deliverResult(code: String) {
        if (hasDeliveredResult) return
        hasDeliveredResult = true
        pendingCode = code
        stopCamera()
        finishResult()
    }

    private fun finishResult() {
        val code = pendingCode ?: return
        if (!isResumed || parentFragmentManager.isStateSaved) return
        pendingCode = null
        dismiss()
        parentFragmentManager.setFragmentResult(RESULT, Bundle().apply { putString(CODE, code) })
    }

    private fun stopCamera() {
        consensus.reset()
        view?.findViewById<TextView>(R.id.isbn_scan_feedback)?.setText(R.string.isbn_scan_reading)
        isCameraBound = false
        controller?.unbind()
    }

    private fun releaseCamera() {
        if (view != null) controller?.cameraInfo?.cameraState?.removeObservers(viewLifecycleOwner)
        stopCamera()
        controller?.clearImageAnalysisAnalyzer()
        preview?.controller = null
        controller = null
        isCameraReady = false
        analyzer?.close()
        analyzer = null
        analysisExecutor?.shutdown()
        analysisExecutor = null
    }

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestCamera() {
        hasRequestedPermission = true
        permission.launch(Manifest.permission.CAMERA)
    }

    private fun renderCamera() {
        if (view == null || !isResumed || hasDeliveredResult) return
        if (!hasPermission()) {
            stopCamera()
            val openSettings =
                hasRequestedPermission && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
            showMessage(
                R.string.isbn_scan_permission,
                if (openSettings) R.string.isbn_scan_settings else R.string.isbn_scan_allow,
            ) {
                if (openSettings) {
                    settings.launch(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            "package:${requireContext().packageName}".toUri(),
                        ),
                    )
                } else {
                    requestCamera()
                }
            }
            return
        }
        requireView().findViewById<View>(R.id.isbn_scan_message_panel).isVisible = false
        if (hasCameraError) {
            showCameraError()
            return
        }
        preview?.isVisible = true
        requireView().findViewById<View>(R.id.isbn_scan_feedback).isVisible = true
        if (!isCameraReady || isCameraBound) return
        val currentController = controller ?: return
        try {
            preview?.controller = currentController
            currentController.bindToLifecycle(viewLifecycleOwner)
            isCameraBound = true
            currentController.cameraInfo?.cameraState?.apply {
                removeObservers(viewLifecycleOwner)
                observe(viewLifecycleOwner) { state ->
                    if (controller === currentController && isCameraBound && isResumed && state.error != null) {
                        showCameraError()
                    }
                }
            }
        } catch (_: RuntimeException) {
            showCameraError()
        }
    }

    private fun showCameraError() {
        if (view == null || hasDeliveredResult) return
        hasCameraError = true
        stopCamera()
        showMessage(R.string.isbn_scan_camera_error, R.string.payment_refresh) {
            initializeCamera()
            renderCamera()
        }
    }

    private fun showMessage(
        message: Int,
        action: Int,
        onClick: () -> Unit,
    ) {
        preview?.isVisible = false
        view?.findViewById<View>(R.id.isbn_scan_feedback)?.isVisible = false
        view?.findViewById<View>(R.id.isbn_scan_message_panel)?.isVisible = true
        view?.findViewById<TextView>(R.id.isbn_scan_message)?.setText(message)
        view?.findViewById<Button>(R.id.isbn_scan_action)?.apply {
            setText(action)
            setOnClickListener { onClick() }
        }
    }

    companion object {
        const val TAG = "IsbnScannerDialog"
        const val RESULT = "isbn_scanner_result"
        const val CODE = "barcode"

        internal fun createDetector(): BarcodeScanner =
            BarcodeScanning.getClient(
                BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13).build(),
            )
    }
}
