package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.AppSettings
import com.example.data.JsonCodec
import com.example.omr.OmrEngine
import com.example.omr.ScoringEngine
import com.example.omr.SheetTemplate
import com.example.omr.SheetTemplateType
import com.example.ui.ScanEventState
import com.example.ui.theme.GradeCorrect
import com.example.ui.theme.GradeWarning
import com.example.ui.theme.GradeWrong
import com.example.ui.theme.JetBrainsMonoFamily
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun ScannerScreen(
    examId: Long,
    examName: String,
    isKeyMode: Boolean,
    initialTemplate: SheetTemplateType,
    settings: AppSettings,
    scanState: ScanEventState,
    onTemplateChange: (SheetTemplateType) -> Unit,
    onBitmapCaptured: (Bitmap, SheetTemplateType) -> Unit,
    onPhotoPicked: (android.net.Uri, SheetTemplateType) -> Unit,
    onOpenScanDetail: (Long) -> Unit,
    onKeyScanned: () -> Unit,
    onDismissResult: () -> Unit,
    onAutoCaptureToggle: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var activeTemplate by remember(initialTemplate) { mutableStateOf(initialTemplate) }
    var showTemplateMenu by remember { mutableStateOf(false) }
    var captureErrorMessage by remember { mutableStateOf<String?>(null) }

    val latestTemplate by rememberUpdatedState(activeTemplate)
    val latestAutoCapture by rememberUpdatedState(settings.autoCapture)
    val latestScanState by rememberUpdatedState(scanState)
    val latestOnBitmapCaptured by rememberUpdatedState(onBitmapCaptured)

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            captureErrorMessage = null
            onPhotoPicked(uri, activeTemplate)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Trigger feedback / navigation on scan result
    LaunchedEffect(scanState) {
        when (scanState) {
            is ScanEventState.Graded -> {
                triggerFeedback(context, settings.vibrationEnabled, settings.soundEnabled)
            }
            is ScanEventState.KeyScanned -> {
                triggerFeedback(context, settings.vibrationEnabled, settings.soundEnabled)
                onKeyScanned()
            }
            else -> Unit
        }
    }

    var torchEnabled by remember { mutableStateOf(false) }
    var detectedCorners by remember { mutableStateOf<OmrEngine.DetectedCorners?>(null) }
    var stableFrames by remember { mutableIntStateOf(0) }
    var lastAutoCaptureMs by remember { mutableLongStateOf(0L) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }

    val analyzerBusy = remember { AtomicBoolean(false) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    LaunchedEffect(torchEnabled, cameraRef) {
        cameraRef?.cameraControl?.enableTorch(torchEnabled)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (hasCameraPermission) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                    val providerFuture = ProcessCameraProvider.getInstance(ctx)
                    providerFuture.addListener({
                        val provider = providerFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val capture = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .setTargetResolution(Size(1440, 1920))
                            .build()
                        imageCaptureRef = capture

                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                            .setTargetResolution(Size(720, 960))
                            .build()

                        analysis.setAnalyzer(analysisExecutor) { proxy ->
                            if (!analyzerBusy.compareAndSet(false, true)) {
                                proxy.close()
                                return@setAnalyzer
                            }
                            try {
                                val raw = proxy.toBitmap()
                                val bmp = rotateBitmap(raw, proxy.imageInfo.rotationDegrees.toFloat())
                                val templateSnapshot = latestTemplate
                                val corners = OmrEngine.detectCornersFast(bmp, templateSnapshot)
                                val mainExec = ContextCompat.getMainExecutor(ctx)
                                mainExec.execute {
                                    detectedCorners = corners
                                    if (corners != null && corners.confidence >= 0.65f &&
                                        latestAutoCapture &&
                                        latestScanState is ScanEventState.Idle
                                    ) {
                                        stableFrames++
                                        val now = System.currentTimeMillis()
                                        if (stableFrames >= 3 && now - lastAutoCaptureMs > 2400L) {
                                            stableFrames = 0
                                            lastAutoCaptureMs = now
                                            captureErrorMessage = null
                                            capturePhoto(
                                                context = ctx,
                                                imageCapture = capture,
                                                onBitmap = { captured ->
                                                    latestOnBitmapCaptured(captured, latestTemplate)
                                                },
                                                onError = { msg ->
                                                    captureErrorMessage = msg
                                                }
                                            )
                                        }
                                    } else {
                                        stableFrames = 0
                                    }
                                }
                                bmp.recycle()
                            } catch (_: Exception) {
                                // Skip frame on transient error
                            } finally {
                                analyzerBusy.set(false)
                                proxy.close()
                            }
                        }

                        try {
                            provider.unbindAll()
                            cameraRef = provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                capture,
                                analysis
                            )
                        } catch (_: Exception) {
                            // Ignore camera bind failure on devices without back camera
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                }
            )

            // Alignment Guide Overlay
            ScannerGuideOverlay(
                detectedCorners = detectedCorners,
                frameAspectRatio = SheetTemplate.specFor(activeTemplate).frameAspectRatio,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Permission Denied / No Camera Fallback
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(56.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Cần quyền Camera để quét phiếu",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Cấp quyền camera để chấm trực tiếp, hoặc chọn ảnh chụp phiếu có sẵn từ thư viện.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Cấp quyền Camera")
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Chọn ảnh từ thư viện", color = Color.White)
                }
            }
        }

        // Top Control Bar + Live Template Picker
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FilledTonalIconButton(
                    onClick = onBack,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.52f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("scanner_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Quay lại")
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.58f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (isKeyMode) "Quét phiếu Đáp án" else "Chấm bài · $examName",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            maxLines = 1
                        )
                        Text(
                            text = if (detectedCorners != null) "Đã khớp 4 góc — sẵn sàng" else "Đưa đủ 4 ô vuông đen vào khung",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (detectedCorners != null) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.78f)
                        )
                    }
                }

                FilledTonalIconButton(
                    onClick = { torchEnabled = !torchEnabled },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (torchEnabled) Color(0xFFFBBF24) else Color.Black.copy(alpha = 0.52f),
                        contentColor = if (torchEnabled) Color.Black else Color.White
                    ),
                    modifier = Modifier.testTag("scanner_torch_button")
                ) {
                    Icon(
                        if (torchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                        contentDescription = "Bật/tắt đèn flash"
                    )
                }
            }

            // Live 1-tap Sheet Template Selector
            Box {
                Surface(
                    onClick = { showTemplateMenu = true },
                    color = Color.Black.copy(alpha = 0.62f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("scanner_template_picker")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Description,
                            contentDescription = null,
                            tint = Color(0xFF5EEAD4),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Mẫu: ${activeTemplate.shortName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = "Chọn mẫu giấy thi",
                            tint = Color.White
                        )
                    }
                }

                DropdownMenu(
                    expanded = showTemplateMenu,
                    onDismissRequest = { showTemplateMenu = false }
                ) {
                    SheetTemplateType.entries.forEach { tpl ->
                        val selected = tpl == activeTemplate
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = tpl.displayName,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = tpl.shortName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            trailingIcon = if (selected) {
                                { Icon(Icons.Filled.Check, contentDescription = "Đang chọn", tint = MaterialTheme.colorScheme.primary) }
                            } else null,
                            onClick = {
                                activeTemplate = tpl
                                stableFrames = 0
                                detectedCorners = null
                                showTemplateMenu = false
                                onTemplateChange(tpl)
                            },
                            modifier = Modifier.testTag("scanner_template_opt_${tpl.id}")
                        )
                    }
                }
            }
        }

        // Processing Spinner
        if (scanState is ScanEventState.Processing) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.align(Alignment.Center)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = Color(0xFF2DD4BF),
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 3.dp
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = "Đang nhận diện phiếu...",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White
                    )
                }
            }
        }

        // Bottom Controls Bar
        AnimatedVisibility(
            visible = scanState is ScanEventState.Idle || scanState is ScanEventState.Error,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val errorToShow = (scanState as? ScanEventState.Error)?.message ?: captureErrorMessage
                if (errorToShow != null) {
                    Surface(
                        color = GradeWrong.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = Color.White)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = errorToShow,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    captureErrorMessage = null
                                    onDismissResult()
                                }
                            ) {
                                Text("OK", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    // Gallery Picker (Zero-permission Android Photo Picker)
                    FilledTonalIconButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.56f),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("scanner_gallery_button")
                    ) {
                        Icon(
                            Icons.Filled.PhotoLibrary,
                            contentDescription = "Chọn ảnh từ thư viện",
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    // Shutter Button
                    Surface(
                        onClick = {
                            captureErrorMessage = null
                            onDismissResult()
                            val cap = imageCaptureRef
                            if (hasCameraPermission && cap != null) {
                                capturePhoto(
                                    context = context,
                                    imageCapture = cap,
                                    onBitmap = { bmp -> onBitmapCaptured(bmp, activeTemplate) },
                                    onError = { msg -> captureErrorMessage = msg }
                                )
                            } else {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        },
                        shape = CircleShape,
                        color = if (detectedCorners != null) Color(0xFF22C55E) else Color.White,
                        modifier = Modifier
                            .size(76.dp)
                            .testTag("scanner_shutter_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = "Chụp & chấm ngay",
                                tint = if (detectedCorners != null) Color.White else Color(0xFF0F172A),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    // Auto Capture Toggle
                    FilledTonalIconButton(
                        onClick = { onAutoCaptureToggle(!settings.autoCapture) },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (settings.autoCapture) Color(0xFF0F766E) else Color.Black.copy(alpha = 0.56f),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("scanner_autocapture_button")
                    ) {
                        Icon(
                            Icons.Outlined.CenterFocusStrong,
                            contentDescription = "Bật/tắt tự động chụp",
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        }

        // Instant Graded Result Banner
        AnimatedVisibility(
            visible = scanState is ScanEventState.Graded,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            if (scanState is ScanEventState.Graded) {
                val res = scanState.result
                val warnings = remember(res.warningsJson) { JsonCodec.decodeStringList(res.warningsJson) }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.extraLarge,
                    elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("instant_result_card")
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "SBD: ${res.studentCode.ifBlank { "--------" }}",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                                Text(
                                    text = "Mã đề: ${res.examCode.ifBlank { "----" }}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Text(
                                        text = ScoringEngine.formatScoreVi(res.totalScore),
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = " /${ScoringEngine.formatScoreVi(res.maxScore)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(bottom = 3.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "P.I: ${ScoringEngine.formatScoreVi(res.p1Score)}đ (${res.p1Correct} đúng)  ·  " +
                                "P.II: ${ScoringEngine.formatScoreVi(res.p2Score)}đ (${res.p2ItemsCorrect} ý)  ·  " +
                                "P.III: ${ScoringEngine.formatScoreVi(res.p3Score)}đ (${res.p3Correct} đúng)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (warnings.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = GradeWarning,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = warnings.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GradeWarning
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { onOpenScanDetail(res.id) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("view_graded_detail_button")
                            ) {
                                Text("Xem & sửa")
                            }
                            Button(
                                onClick = onDismissResult,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("scan_next_button")
                            ) {
                                Text("Chấm phiếu tiếp")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerGuideOverlay(
    detectedCorners: OmrEngine.DetectedCorners?,
    frameAspectRatio: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val ratio = frameAspectRatio.coerceIn(1.25f, 1.65f)
        val marginX = size.width * 0.08f
        val guideW = size.width - marginX * 2f
        val guideH = (guideW * ratio).coerceAtMost(size.height * 0.68f)
        val finalW = guideH / ratio
        val left = (size.width - finalW) / 2f
        val top = (size.height - guideH) / 2f + size.height * 0.01f
        val right = left + finalW
        val bottom = top + guideH
        val cornerLen = finalW * 0.10f

        val guideColor = if (detectedCorners != null) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.85f)
        val stroke = Stroke(width = 7f, cap = StrokeCap.Round)

        // Subtle dark corner brackets
        val path = Path().apply {
            moveTo(left, top + cornerLen); lineTo(left, top); lineTo(left + cornerLen, top)
            moveTo(right - cornerLen, top); lineTo(right, top); lineTo(right, top + cornerLen)
            moveTo(left, bottom - cornerLen); lineTo(left, bottom); lineTo(left + cornerLen, bottom)
            moveTo(right - cornerLen, bottom); lineTo(right, bottom); lineTo(right, bottom - cornerLen)
        }
        drawPath(path, color = guideColor, style = stroke)

        // Draw dynamic snapped polygon when 4 black corners detected
        if (detectedCorners != null) {
            val poly = Path().apply {
                moveTo(detectedCorners.topLeft.x * size.width, detectedCorners.topLeft.y * size.height)
                lineTo(detectedCorners.topRight.x * size.width, detectedCorners.topRight.y * size.height)
                lineTo(detectedCorners.bottomRight.x * size.width, detectedCorners.bottomRight.y * size.height)
                lineTo(detectedCorners.bottomLeft.x * size.width, detectedCorners.bottomLeft.y * size.height)
                close()
            }
            drawPath(poly, color = GradeCorrect.copy(alpha = 0.18f))
            drawPath(poly, color = Color(0xFF4ADE80), style = Stroke(width = 5f))
            listOf(
                detectedCorners.topLeft,
                detectedCorners.topRight,
                detectedCorners.bottomLeft,
                detectedCorners.bottomRight
            ).forEach { pt ->
                drawCircle(
                    color = Color(0xFF4ADE80),
                    radius = 12f,
                    center = Offset(pt.x * size.width, pt.y * size.height)
                )
            }
        }
    }
}

private fun capturePhoto(
    context: Context,
    imageCapture: ImageCapture,
    onBitmap: (Bitmap) -> Unit,
    onError: (String) -> Unit
) {
    imageCapture.takePicture(
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    val decoded = try {
                        val buffer = image.planes[0].buffer
                        val bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } catch (_: Exception) {
                        null
                    }
                    if (decoded != null) {
                        val rotated = rotateBitmap(decoded, image.imageInfo.rotationDegrees.toFloat())
                        onBitmap(rotated)
                    } else {
                        onError("Không đọc được ảnh chụp từ camera. Vui lòng thử lại.")
                    }
                } finally {
                    image.close()
                }
            }

            override fun onError(exception: ImageCaptureException) {
                onError("Không thể chụp ảnh: ${exception.message ?: "lỗi camera"}")
            }
        }
    )
}

private fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
    if (degrees == 0f) return source
    val matrix = Matrix().apply { postRotate(degrees) }
    val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    if (rotated !== source) source.recycle()
    return rotated
}

private fun triggerFeedback(context: Context, vibrate: Boolean, sound: Boolean) {
    if (vibrate) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(VibratorManager::class.java)
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.vibrate(VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (_: Exception) {
            // Ignore vibration error on devices without vibrator
        }
    }
    if (sound) {
        try {
            ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)
                .startTone(ToneGenerator.TONE_PROP_BEEP, 110)
        } catch (_: Exception) {
            // Ignore sound error
        }
    }
}
