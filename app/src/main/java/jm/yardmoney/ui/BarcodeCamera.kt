package jm.yardmoney.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import jm.yardmoney.core.ProductScanSession
import jm.yardmoney.receipts.createProductBarcodeScanner
import jm.yardmoney.receipts.productCodes

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
internal fun BarcodeCamera(
    onDismiss: () -> Unit,
    onDetected: (String) -> Unit,
    onManual: () -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    fun granted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    var permission by remember { mutableStateOf(granted()) }
    var error by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf(false) }
    var multiple by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torch by remember { mutableStateOf(false) }
    val latestDetected by rememberUpdatedState(onDetected)
    val main = remember(context) { ContextCompat.getMainExecutor(context) }
    val previewView =
        remember(context) {
            PreviewView(context).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            }
        }
    val request =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            permission = it
        }
    LaunchedEffect(Unit) { if (!permission) request.launch(Manifest.permission.CAMERA) }
    DisposableEffect(owner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permission = granted()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(permission, owner, retry) {
        val active = AtomicBoolean(true)
        val session = ProductScanSession()
        var provider: ProcessCameraProvider? = null
        var boundCamera: Camera? = null
        var cameraObserver: Observer<CameraState>? = null
        val preview =
            Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
        val analysis =
            ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
        val worker = if (permission) Executors.newSingleThreadExecutor() else null
        val scanner = if (permission) createProductBarcodeScanner() else null
        ready = false
        error = null
        camera = null
        torch = false
        multiple = false
        if (permission && worker != null && scanner != null) {
            analysis.setAnalyzer(worker) { frame ->
                if (!active.get() || session.complete) frame.close()
                else
                    try {
                        val image = frame.image
                        if (image == null) {
                            frame.close()
                            return@setAnalyzer
                        }
                        scanner
                            .process(
                                InputImage.fromMediaImage(image, frame.imageInfo.rotationDegrees)
                            )
                            .addOnSuccessListener(main) { barcodes ->
                                if (
                                    active.get() &&
                                        !session.complete &&
                                        owner.lifecycle.currentState.isAtLeast(
                                            Lifecycle.State.RESUMED
                                        )
                                ) {
                                    val codes = productCodes(barcodes)
                                    multiple = codes.size > 1
                                    session.accept(codes)?.let { latestDetected(it) }
                                }
                            }
                            .addOnFailureListener(main) {
                                if (active.get())
                                    error =
                                        "Could not read this frame. Try again or enter the barcode instead."
                            }
                            .addOnCompleteListener { frame.close() }
                    } catch (_: Exception) {
                        frame.close()
                        main.execute {
                            if (active.get())
                                error =
                                    "Could not read the camera image. Try again or enter the barcode instead."
                        }
                    }
            }
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener(
                {
                    if (active.get())
                        try {
                            val available = future.get()
                            provider = available
                            val bound =
                                available.bindToLifecycle(
                                    owner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    analysis,
                                )
                            boundCamera = bound
                            camera = bound
                            val observer =
                                Observer<CameraState> { state ->
                                    if (active.get()) {
                                        ready = state.type == CameraState.Type.OPEN
                                        if (state.error != null)
                                            error =
                                                "The camera is unavailable. Close other camera apps and try again, or enter the barcode instead."
                                    }
                                }
                            cameraObserver = observer
                            bound.cameraInfo.cameraState.observe(owner, observer)
                        } catch (_: Exception) {
                            error =
                                "Could not open the back camera. Close other camera apps and try again, or enter the barcode instead."
                        }
                },
                main,
            )
        }
        onDispose {
            active.set(false)
            analysis.clearAnalyzer()
            cameraObserver?.let { boundCamera?.cameraInfo?.cameraState?.removeObserver(it) }
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            runCatching { provider?.unbind(preview, analysis) }
            try {
                scanner?.close()
            } finally {
                worker?.shutdown()
            }
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Scan product barcode", style = MaterialTheme.typography.headlineSmall)
                BarcodeCameraStatus(permission, ready, multiple, error)
                if (permission) {
                    Box(
                        Modifier.fillMaxWidth().height(280.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                        Canvas(Modifier.fillMaxSize()) {
                            val width = size.width * .85f
                            val height = size.height * .45f
                            drawRect(
                                Color.White,
                                Offset((size.width - width) / 2, (size.height - height) / 2),
                                Size(width, height),
                                style = Stroke(2.dp.toPx()),
                            )
                        }
                    }
                    if (camera?.cameraInfo?.hasFlashUnit() == true)
                        OutlinedButton(
                            {
                                val enabled = !torch
                                val target = camera
                                if (target != null) {
                                    val change = target.cameraControl.enableTorch(enabled)
                                    change.addListener(
                                        {
                                            if (camera === target)
                                                try {
                                                    change.get()
                                                    torch = enabled
                                                } catch (_: Exception) {
                                                    error =
                                                        "Could not change the camera light. Try brighter lighting."
                                                }
                                        },
                                        main,
                                    )
                                }
                            },
                            enabled = ready,
                        ) {
                            Text(if (torch) "Turn light off" else "Turn light on")
                        }
                    if (error != null) OutlinedButton({ retry++ }) { Text("Try camera again") }
                } else {
                    Button({ request.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
                    TextButton({
                        try {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    "package:${context.packageName}".toUri(),
                                )
                            )
                        } catch (_: Exception) {
                            error =
                                "Could not open settings. Allow camera access in Android settings."
                        }
                    }) {
                        Text("App settings")
                    }
                }
                Text(
                    "Keep one product barcode inside the guide. Move closer if the bars are small. Scanning runs on this device; images are not saved or uploaded.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onManual, modifier = Modifier.fillMaxWidth()) {
                    Text("Enter barcode instead")
                }
                TextButton(onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel scan") }
            }
        }
    }
}

@Composable
internal fun BarcodeCameraStatus(
    permission: Boolean,
    ready: Boolean,
    multiple: Boolean,
    error: String?,
) {
    Text(
        when {
            !permission ->
                "Camera access is needed to scan a product. You can allow it or enter the barcode instead."
            error != null -> error
            multiple -> "More than one barcode is visible. Keep just one product barcode in view."
            ready -> "Camera ready. Point it at the barcode on a package."
            else -> "Opening camera…"
        },
        color =
            if (error != null) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurface,
    )
}
