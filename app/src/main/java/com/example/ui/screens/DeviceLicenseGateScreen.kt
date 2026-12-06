package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.security.AccessGateState
import com.example.security.EndpointAssembler
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay

private val GateBg = Color(0xFF080B16)
private val GatePanelTop = Color(0xED151E32)
private val GatePanelBottom = Color(0xF20F1525)
private val GateLine = Color(0x1FBECDFF)
private val GateText = Color(0xFFF4F6FF)
private val GateMuted = Color(0xFF8994B2)
private val GateCyan = Color(0xFF65E6F2)
private val GateBlue = Color(0xFF6488FF)
private val GateViolet = Color(0xFF9B78FF)
private val GateGreen = Color(0xFF54E0B0)
private val GateAmber = Color(0xFFFFCA78)

@Composable
fun DeviceLicenseGateScreen(
    gateState: AccessGateState,
    onRetryVerify: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var copiedFeedback by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        // Unskippable device license lock screen
    }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1_800L)
            copiedFeedback = false
        }
    }

    val hwid = gateState.currentHwid
    val isChecking = gateState is AccessGateState.Checking
    val isTampered = gateState is AccessGateState.Tampered
    val isOffline = gateState is AccessGateState.DeviceLocked && gateState.isOfflineOrError

    val heroTitle = when (gateState) {
        is AccessGateState.Checking -> "Verifying your device"
        is AccessGateState.Tampered -> "Security check failed"
        is AccessGateState.DeviceLocked -> if (gateState.isOfflineOrError) {
            "Connection required"
        } else {
            "Activation required"
        }
        is AccessGateState.ForceUpdate -> "Update required"
        is AccessGateState.Approved -> "Device verified"
    }

    val heroSubtitle = when (gateState) {
        is AccessGateState.Checking -> "Please wait while META AUTO PRO securely checks your license."
        is AccessGateState.Tampered -> {
            val reasonText = gateState.reasons.filter { it.isNotBlank() }.joinToString(" • ")
            if (reasonText.isNotEmpty()) {
                "App integrity check failed ($reasonText). Please install the official release."
            } else {
                "App integrity or environment verification failed. Please install the official release."
            }
        }
        is AccessGateState.DeviceLocked -> gateState.reason
        is AccessGateState.ForceUpdate -> "A required update must be installed before continuing."
        is AccessGateState.Approved -> "License verified."
    }

    val statusChipText = when {
        isChecking -> "CHECKING"
        isTampered -> "TAMPERED"
        isOffline -> "OFFLINE"
        else -> "NOT ACTIVATED"
    }
    val statusWarn = !isChecking

    val infiniteTransition = rememberInfiniteTransition(label = "license_gate_anim")
    val outerOrbitDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "outer_orbit"
    )
    val innerOrbitDeg by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "inner_orbit"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "step_pulse"
    )
    val shimmerOffset by infiniteTransition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "cta_shine"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(GateBg)
            .testTag("hwid_gate_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        // Atmospheric radial glow + subtle grid matching AUTO_META_PRO.HTML
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x2B4767FF), Color.Transparent),
                    center = Offset(size.width * 0.16f, size.height * 0.08f),
                    radius = size.maxDimension * 0.45f
                ),
                center = Offset(size.width * 0.16f, size.height * 0.08f),
                radius = size.maxDimension * 0.45f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x266844D2), Color.Transparent),
                    center = Offset(size.width * 0.92f, size.height * 0.35f),
                    radius = size.maxDimension * 0.40f
                ),
                center = Offset(size.width * 0.92f, size.height * 0.35f),
                radius = size.maxDimension * 0.40f
            )
            val stepPx = 34.dp.toPx()
            val gridHeightLimit = size.height * 0.88f
            var x = 0f
            while (x <= size.width) {
                drawLine(
                    color = Color(0x06FFFFFF),
                    start = Offset(x, 0f),
                    end = Offset(x, gridHeightLimit),
                    strokeWidth = 1f
                )
                x += stepPx
            }
            var y = 0f
            while (y <= gridHeightLimit) {
                val fade = (1f - (y / gridHeightLimit)).coerceIn(0f, 1f)
                drawLine(
                    color = Color.White.copy(alpha = 0.02f * fade),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
                y += stepPx
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 460.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Topbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color(0xFF8A9CFF),
                                        Color(0xFF596DFF),
                                        Color(0xFF8F69FF)
                                    )
                                )
                            )
                            .border(1.dp, Color(0x45FFFFFF), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = Color.White)) { append("M") }
                                withStyle(SpanStyle(color = Color(0xFFD8FAFF))) { append("A") }
                            },
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            letterSpacing = (-1).sp
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            letterSpacing = 1.25.sp,
                            color = GateText,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = stringResource(R.string.app_subtitle),
                            fontFamily = DmSansFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 9.sp,
                            letterSpacing = 2.3.sp,
                            color = Color(0xFF8C9ABD),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Surface(
                    color = Color(0x08FFFFFF),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, GateLine)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isTampered) GateAmber else GateGreen)
                        )
                        Text(
                            text = "SECURE CHECK",
                            fontFamily = DmSansFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp,
                            color = Color(0xFFB9C4DF)
                        )
                    }
                }
            }

            // Hero Orbital Shield
            Box(
                modifier = Modifier
                    .size(128.dp)
                    .padding(bottom = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x42657DFF), Color.Transparent)
                        ),
                        radius = size.minDimension * 0.39f
                    )
                    rotate(outerOrbitDeg) {
                        drawCircle(
                            color = Color(0x407C8FFF),
                            radius = size.minDimension * 0.49f,
                            style = Stroke(width = 1.2.dp.toPx())
                        )
                        drawArc(
                            color = GateCyan,
                            startAngle = -110f,
                            sweepAngle = 82f,
                            useCenter = false,
                            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = GateViolet,
                            startAngle = -20f,
                            sweepAngle = 72f,
                            useCenter = false,
                            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                    rotate(innerOrbitDeg) {
                        drawCircle(
                            color = Color(0x358CA0FF),
                            radius = size.minDimension * 0.40f,
                            style = Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                            )
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF27365D), Color(0xFF141D35))
                            )
                        )
                        .border(1.dp, Color(0x45A7B7FF), RoundedCornerShape(26.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isTampered || !isChecking) AppIcons.Lock else AppIcons.Shield,
                        contentDescription = "Device Verification Shield",
                        tint = if (isTampered) GateAmber else Color(0xFF8CECF4),
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.device_auth_eyebrow),
                fontFamily = DmSansFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 3.sp,
                color = GateCyan
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = heroTitle,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 27.sp,
                letterSpacing = (-1.0).sp,
                lineHeight = 31.sp,
                color = GateText,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(9.dp))
            Text(
                text = heroSubtitle,
                fontFamily = DmSansFontFamily,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = GateMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 320.dp)
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Main Panel
            Surface(
                color = Color.Transparent,
                shape = RoundedCornerShape(25.dp),
                border = BorderStroke(1.dp, GateLine),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(listOf(GatePanelTop, GatePanelBottom)),
                        RoundedCornerShape(25.dp)
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(19.dp)
                ) {
                    // 3-step stepper
                    StepProgressHeader(
                        isChecking = isChecking,
                        isOffline = isOffline,
                        isTampered = isTampered,
                        pulseAlpha = pulseAlpha
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    // Gradient Device ID Card
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(19.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color(0xFF1B2A4B),
                                        Color(0xFF172039),
                                        Color(0xFF211D42)
                                    )
                                )
                            )
                            .border(1.dp, Color(0x38839CFF), RoundedCornerShape(19.dp))
                            .padding(17.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "YOUR DEVICE ID",
                                    fontFamily = DmSansFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    letterSpacing = 1.5.sp,
                                    color = Color(0xFF9EACCB)
                                )
                                Surface(
                                    color = if (statusWarn) Color(0xFF49351F) else Color(0xFF173D3C),
                                    shape = CircleShape,
                                    border = BorderStroke(
                                        1.dp,
                                        if (statusWarn) Color(0x44E5AD5B) else Color(0x354BD9AD)
                                    ),
                                    modifier = Modifier.testTag("hwid_status_badge")
                                ) {
                                    Text(
                                        text = statusChipText,
                                        fontFamily = DmSansFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.sp,
                                        letterSpacing = 0.8.sp,
                                        color = if (statusWarn) Color(0xFFFFD18A) else Color(0xFF71E6BD),
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            SelectionContainer {
                                val parts = remember(hwid) { hwid.split("-") }
                                Text(
                                    text = buildAnnotatedString {
                                        parts.forEachIndexed { idx, part ->
                                            if (idx > 0) {
                                                withStyle(SpanStyle(color = Color(0xFF7587B1))) {
                                                    append("-")
                                                }
                                            }
                                            withStyle(SpanStyle(color = GateText)) {
                                                append(part)
                                            }
                                        }
                                    },
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 19.sp,
                                    letterSpacing = 0.8.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("hwid_code_text")
                                )
                            }

                            Spacer(modifier = Modifier.height(15.dp))

                            val copyBg by animateColorAsState(
                                targetValue = if (copiedFeedback) Color(0xFFDFFCF2) else Color(0x0CFFFFFF),
                                animationSpec = tween(200),
                                label = "copy_btn_bg"
                            )
                            val copyFg by animateColorAsState(
                                targetValue = if (copiedFeedback) Color(0xFF087E5B) else Color(0xFFEEF2FF),
                                animationSpec = tween(200),
                                label = "copy_btn_fg"
                            )

                            OutlinedButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("Device HWID", hwid))
                                    copiedFeedback = true
                                },
                                shape = RoundedCornerShape(13.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = copyBg,
                                    contentColor = copyFg
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (copiedFeedback) Color(0xFFDFFCF2) else Color(0x20FFFFFF)
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("copy_hwid_button")
                            ) {
                                Icon(
                                    imageVector = if (copiedFeedback) AppIcons.Check else AppIcons.ContentCopy,
                                    contentDescription = "Copy Device ID",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        if (copiedFeedback) R.string.device_id_copied else R.string.copy_device_id
                                    ),
                                    fontFamily = DmSansFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    letterSpacing = 0.4.sp
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Button(
                                onClick = onRetryVerify,
                                enabled = !isChecking,
                                shape = RoundedCornerShape(13.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF22335C),
                                    contentColor = GateCyan,
                                    disabledContainerColor = Color(0xFF192442),
                                    disabledContentColor = GateMuted
                                ),
                                border = BorderStroke(1.dp, GateBlue.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("verify_hwid_button")
                            ) {
                                if (isChecking) {
                                    CircularProgressIndicator(
                                        color = GateCyan,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "VERIFYING...",
                                        fontFamily = DmSansFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        letterSpacing = 0.5.sp
                                    )
                                } else {
                                    Text(
                                        text = stringResource(
                                            if (isOffline) R.string.retry_verification else R.string.verify_access
                                        ),
                                        fontFamily = DmSansFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        letterSpacing = 0.5.sp
                                    )
                                }
                            }
                        }
                    }

                    // Instruction note
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 3.dp, end = 3.dp, top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(23.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF273451)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "i",
                                fontFamily = DmSansFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = Color(0xFF9FB4FF)
                            )
                        }
                        Text(
                            text = buildAnnotatedString {
                                if (isTampered) {
                                    withStyle(SpanStyle(color = Color(0xFFFFD18A), fontWeight = FontWeight.Bold)) {
                                        append("Security notice. ")
                                    }
                                    append("Install the official APK build without third-party re-signing or hooking tools, then tap Verify Access.")
                                } else {
                                    withStyle(SpanStyle(color = Color(0xFFE5EAFF), fontWeight = FontWeight.Bold)) {
                                        append("Activation required. ")
                                    }
                                    append("Copy your device ID and send it to the administrator on Telegram to request license activation.")
                                }
                            },
                            fontFamily = DmSansFontFamily,
                            fontSize = 11.5.sp,
                            lineHeight = 18.sp,
                            color = GateMuted,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Primary CONTACT ADMIN Telegram CTA with shimmer sweep
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF526FFF),
                                Color(0xFF7864F4),
                                Color(0xFF9A68EF)
                            )
                        )
                    )
                    .border(1.dp, Color(0x55C0CAFF), RoundedCornerShape(16.dp))
                    .clickable {
                        runCatching {
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(EndpointAssembler.telegramAdminUrl())
                            ).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    }
                    .testTag("contact_admin_telegram_button"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val startX = size.width * shimmerOffset
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.Transparent, Color(0x35FFFFFF), Color.Transparent),
                            start = Offset(startX - size.width * 0.25f, 0f),
                            end = Offset(startX + size.width * 0.25f, size.height)
                        )
                    )
                }
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Send,
                        contentDescription = "Contact Admin on Telegram",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.contact_admin),
                        fontFamily = DmSansFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        letterSpacing = 0.4.sp,
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(15.dp))

            Text(
                text = buildAnnotatedString {
                    append("Protected access for ")
                    withStyle(SpanStyle(color = Color(0xFF91A0C5), fontWeight = FontWeight.SemiBold)) {
                        append("META AUTO PRO")
                    }
                    append("\nLicense status is checked online when the app opens.")
                },
                fontFamily = DmSansFontFamily,
                fontSize = 10.sp,
                lineHeight = 16.sp,
                color = Color(0xFF65718E),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
    }
}

private enum class StepDotState { DONE, RUNNING, WARN, PENDING }

@Composable
private fun StepProgressHeader(
    isChecking: Boolean,
    isOffline: Boolean,
    isTampered: Boolean,
    pulseAlpha: Float
) {
    val step1State = if (isOffline) StepDotState.WARN else StepDotState.DONE
    val step2State = when {
        isTampered -> StepDotState.WARN
        isChecking -> StepDotState.RUNNING
        else -> StepDotState.DONE
    }
    val step3State = when {
        isChecking -> StepDotState.PENDING
        else -> StepDotState.WARN
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 42.dp)
                .padding(top = 13.dp)
                .height(1.dp)
                .background(Color(0x1AFFFFFF))
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            StepDotItem("CONNECTED", step1State, pulseAlpha, Modifier.weight(1f))
            StepDotItem("DEVICE READ", step2State, pulseAlpha, Modifier.weight(1f))
            StepDotItem("LICENSE", step3State, pulseAlpha, Modifier.weight(1f))
        }
    }
}

@Composable
private fun StepDotItem(
    label: String,
    state: StepDotState,
    pulseAlpha: Float,
    modifier: Modifier = Modifier
) {
    val bgColor = when (state) {
        StepDotState.DONE -> Color(0xFF173D3C)
        StepDotState.RUNNING -> Color(0xFF202D55)
        StepDotState.WARN -> Color(0xFF49351F)
        StepDotState.PENDING -> Color(0xFF222C43)
    }
    val borderColor = when (state) {
        StepDotState.DONE -> Color(0x664BD9AD)
        StepDotState.RUNNING -> Color(0xFF7790FF)
        StepDotState.WARN -> Color(0xFFD89C4B)
        StepDotState.PENDING -> Color(0x17FFFFFF)
    }
    val textColor = when (state) {
        StepDotState.DONE, StepDotState.RUNNING -> Color(0xFFDCE5FF)
        StepDotState.WARN -> Color(0xFFF4D7B2)
        StepDotState.PENDING -> Color(0xFF707D9D)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(27.dp)
                .clip(CircleShape)
                .background(bgColor)
                .border(1.dp, borderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            when (state) {
                StepDotState.DONE -> Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = label,
                    tint = GateGreen,
                    modifier = Modifier.size(14.dp)
                )
                StepDotState.RUNNING -> Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF91A5FF).copy(alpha = pulseAlpha))
                )
                StepDotState.WARN -> Text(
                    text = "!",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = GateAmber
                )
                StepDotState.PENDING -> Unit
            }
        }
        Text(
            text = label,
            fontFamily = DmSansFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 0.2.sp,
            color = textColor,
            maxLines = 1
        )
    }
}
