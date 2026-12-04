package com.example.ui.screens

import android.graphics.Paint
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.SpinStatus
import com.example.data.model.SpinWheelGeometry
import com.example.data.model.SpinWheelResult
import com.example.ui.theme.GoldDark
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.GoldWarm
import com.example.ui.theme.LightCardBorder
import com.example.ui.theme.LightGoldTint
import com.example.ui.theme.LightSurfaceVariant
import com.example.ui.theme.PureBlack
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RedDiscount
import com.example.ui.theme.TextMutedLight
import com.example.ui.theme.TextSecondaryLight
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.SpinAdMobInterstitialManager
import com.example.util.SpinSoundEffects
import com.example.util.findActivity
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

private val SpinGold = GoldPrimary
private val SpinGoldHighlight = GoldWarm
private val SpinGoldDark = GoldDark
private val SpinBgSurface = PureWhite
private val SpinCardLight = LightSurfaceVariant
private val SpinWedgeEven = PureWhite
private val SpinWedgeOdd = LightGoldTint

@Composable
fun FloatingSpinAndWinButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val infiniteTransition = rememberInfiniteTransition(label = "spin_fab_pulse")
  val bobOffsetY by infiniteTransition.animateFloat(
    initialValue = 0f,
    targetValue = -3f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
      repeatMode = RepeatMode.Reverse
    ),
    label = "spin_fab_bob"
  )

  Surface(
    onClick = onClick,
    shape = CircleShape,
    color = SpinGold,
    border = BorderStroke(1.5.dp, SpinGoldHighlight),
    shadowElevation = 8.dp,
    modifier = modifier
      .padding(start = 16.dp, bottom = 12.dp)
      .offset(y = bobOffsetY.dp)
      .size(54.dp)
      .shadow(8.dp, CircleShape)
      .testTag("floating_spin_button")
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.radialGradient(
            colors = listOf(SpinGoldHighlight, SpinGold, SpinGoldDark)
          ),
          shape = CircleShape
        ),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = Icons.Default.CardGiftcard,
        contentDescription = "Spin & Win",
        tint = PureBlack,
        modifier = Modifier.size(26.dp)
      )
    }
  }
}

@Composable
fun SpinAndWinPopup(
  viewModel: ShopViewModel
) {
  val context = LocalContext.current
  val isLoggedIn by viewModel.isUserLoggedIn.collectAsState()
  val spinStatus by viewModel.spinStatus.collectAsState()
  val isSpinLoading by viewModel.isSpinLoading.collectAsState()
  val isSpinAnimating by viewModel.isSpinAnimating.collectAsState()
  val pendingResult by viewModel.pendingSpinAnimationResult.collectAsState()
  val spinResult by viewModel.spinResult.collectAsState()
  val spinError by viewModel.spinErrorMessage.collectAsState()
  val isMuted by viewModel.isSpinMuted.collectAsState()
  val countdownText by viewModel.spinCountdownText.collectAsState()

  val wheelRotation = remember { Animatable(0f) }
  val pointerFlickAngle = remember { Animatable(0f) }
  var lastDividerStep by remember { mutableIntStateOf(0) }
  val flickScope = rememberCoroutineScope()
  val currentIsMuted by rememberUpdatedState(isMuted)

  // Preload Spin & Win interstitial in advance when popup opens on physical devices
  LaunchedEffect(Unit) {
    SpinAdMobInterstitialManager.preload(context)
  }

  // Trigger ~4 second multi-turn wheel animation only after server returns the result
  LaunchedEffect(pendingResult) {
    val result = pendingResult ?: return@LaunchedEffect
    val targetIndex = SpinWheelGeometry.resolveSegmentIndex(result.label, result.resultKind)
    val targetAngle = SpinWheelGeometry.computeTargetRotation(
      currentRotation = wheelRotation.value,
      segmentIndex = targetIndex,
      extraFullTurns = 6
    )

    lastDividerStep = SpinWheelGeometry.dividerStepForRotation(wheelRotation.value)

    wheelRotation.animateTo(
      targetValue = targetAngle,
      animationSpec = tween(
        durationMillis = 4000,
        easing = CubicBezierEasing(0.10f, 0.86f, 0.22f, 1f)
      )
    ) {
      val step = SpinWheelGeometry.dividerStepForRotation(value)
      if (step != lastDividerStep) {
        lastDividerStep = step
        SpinSoundEffects.playTick(currentIsMuted)
        flickScope.launch {
          pointerFlickAngle.snapTo(-24f)
          pointerFlickAngle.animateTo(
            targetValue = 0f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f)
          )
        }
      }
    }

    // After every successful spin, try showing a preloaded interstitial ad;
    // if unavailable, invoke onComplete immediately so the reward displays right away.
    SpinAdMobInterstitialManager.showAfterSuccessfulSpin(
      activity = context.findActivity(),
      spinId = result.spinId
    ) {
      if (!result.isRetry) {
        SpinSoundEffects.playWin(currentIsMuted)
      }
      viewModel.onSpinAnimationFinished(result)
    }
  }

  fun handleClose() {
    if (isSpinAnimating) return
    viewModel.closeSpinPopup()
  }

  SpinAndWinPopupContent(
    isLoggedIn = isLoggedIn,
    spinStatus = spinStatus,
    isLoading = isSpinLoading,
    isSpinning = isSpinAnimating,
    wheelRotationDegrees = wheelRotation.value,
    pointerFlickDegrees = pointerFlickAngle.value,
    spinResult = spinResult,
    spinError = spinError,
    countdownText = countdownText,
    isMuted = isMuted,
    onToggleMute = { viewModel.toggleSpinMute() },
    onSpinClick = { viewModel.requestSpinWheel() },
    onLoginClick = { viewModel.openLoginFromSpin() },
    onCloseClick = { handleClose() }
  )
}

@Composable
internal fun SpinAndWinPopupContent(
  isLoggedIn: Boolean,
  spinStatus: SpinStatus,
  isLoading: Boolean,
  isSpinning: Boolean,
  wheelRotationDegrees: Float,
  pointerFlickDegrees: Float,
  spinResult: SpinWheelResult?,
  spinError: String?,
  countdownText: String,
  isMuted: Boolean,
  onToggleMute: () -> Unit,
  onSpinClick: () -> Unit,
  onLoginClick: () -> Unit,
  onCloseClick: () -> Unit
) {
  val clipboardManager = LocalClipboardManager.current
  val context = LocalContext.current
  var copiedCode by remember(spinResult) { mutableStateOf(false) }

  Dialog(
    onDismissRequest = {
      if (!isSpinning) onCloseClick()
    },
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      dismissOnBackPress = !isSpinning,
      dismissOnClickOutside = !isSpinning
    )
  ) {
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = SpinBgSurface,
      border = BorderStroke(1.5.dp, SpinGold),
      shadowElevation = 16.dp,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 20.dp)
        .widthIn(max = 420.dp)
        .testTag("spin_popup_dialog")
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        // Header Row: Mute, Title + Subtitle, Close
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          IconButton(
            onClick = onToggleMute,
            modifier = Modifier
              .size(48.dp)
              .clip(CircleShape)
              .background(SpinCardLight)
              .border(1.dp, SpinGold.copy(alpha = 0.5f), CircleShape)
              .testTag("spin_mute_button")
          ) {
            Icon(
              imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
              contentDescription = if (isMuted) "Unmute Spin Sound" else "Mute Spin Sound",
              tint = if (isMuted) TextMutedLight else SpinGoldDark
            )
          }

          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f)
          ) {
            Text(
              text = "Spin & Win",
              color = PureBlack,
              fontFamily = FontFamily.Serif,
              fontWeight = FontWeight.Bold,
              fontSize = 22.sp,
              textAlign = TextAlign.Center
            )
            Text(
              text = "One spin every 24 hours.",
              color = TextSecondaryLight,
              fontSize = 12.sp,
              textAlign = TextAlign.Center
            )
          }

          IconButton(
            onClick = onCloseClick,
            enabled = !isSpinning,
            modifier = Modifier
              .size(48.dp)
              .clip(CircleShape)
              .background(SpinCardLight)
              .border(1.dp, SpinGold.copy(alpha = 0.5f), CircleShape)
              .testTag("spin_close_button")
          ) {
            Icon(
              imageVector = Icons.Default.Close,
              contentDescription = "Close Spin & Win",
              tint = if (isSpinning) TextMutedLight.copy(alpha = 0.4f) else PureBlack
            )
          }
        }

        // Wheel + Animated Top Pointer
        SpinWheelSection(
          wheelRotationDegrees = wheelRotationDegrees,
          pointerFlickDegrees = pointerFlickDegrees,
          isSpinning = isSpinning
        )

        // Cooldown Countdown Banner (HH:MM:SS)
        if (countdownText.isNotBlank() && (!spinStatus.canSpin || spinResult != null)) {
          Surface(
            color = LightGoldTint,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, SpinGold.copy(alpha = 0.55f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("spin_cooldown_banner")
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(
                imageVector = Icons.Default.Timer,
                contentDescription = null,
                tint = SpinGoldDark,
                modifier = Modifier.size(18.dp)
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Next spin in $countdownText",
                color = PureBlack,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace
              )
            }
          }
        }

        // Result State Inside Popup (Shown first after spin completes)
        if (spinResult != null) {
          SpinResultCard(
            result = spinResult,
            copied = copiedCode,
            onCopyCode = { code ->
              clipboardManager.setText(AnnotatedString(code))
              copiedCode = true
              Toast.makeText(context, "Coupon $code copied!", Toast.LENGTH_SHORT).show()
            }
          )

          Button(
            onClick = onCloseClick,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = SpinGold,
              contentColor = PureBlack
            ),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("spin_result_close_button")
          ) {
            Text("Close", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
          }
        } else {
          // Error Message Card (if RPC returned an error or offline)
          if (!spinError.isNullOrBlank()) {
            Surface(
              color = Color(0xFFFEF2F2),
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, RedDiscount.copy(alpha = 0.55f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("spin_error_card")
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.ErrorOutline,
                  contentDescription = null,
                  tint = RedDiscount,
                  modifier = Modifier.size(20.dp)
                )
                Text(
                  text = spinError,
                  color = PureBlack,
                  fontSize = 13.sp,
                  fontWeight = FontWeight.Medium
                )
              }
            }
          }

          // Primary "Spin now" Button (disabled if not logged in, in cooldown, loading, or spinning)
          val canSpinNow = isLoggedIn && spinStatus.enabled && spinStatus.canSpin && !isLoading && !isSpinning
          Button(
            onClick = onSpinClick,
            enabled = canSpinNow,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = SpinGold,
              contentColor = PureBlack,
              disabledContainerColor = LightSurfaceVariant,
              disabledContentColor = TextMutedLight
            ),
            modifier = Modifier
              .fillMaxWidth()
              .height(50.dp)
              .testTag("spin_now_button")
          ) {
            if (isLoading) {
              CircularProgressIndicator(
                color = PureBlack,
                strokeWidth = 2.dp,
                modifier = Modifier.size(20.dp)
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Preparing Spin...", fontWeight = FontWeight.Bold)
            } else if (isSpinning) {
              Text("Spinning...", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            } else {
              Text("Spin now", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            }
          }

          // Not Logged In Prompt + Login Button
          if (!isLoggedIn) {
            OutlinedButton(
              onClick = onLoginClick,
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.2.dp, SpinGold),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = PureBlack),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("spin_login_button")
            ) {
              Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = SpinGoldDark,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Log in to spin", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SpinWheelSection(
  wheelRotationDegrees: Float,
  pointerFlickDegrees: Float,
  isSpinning: Boolean
) {
  val idleTransition = rememberInfiniteTransition(label = "pointer_idle_bob")
  val idleBobDp by idleTransition.animateFloat(
    initialValue = 0f,
    targetValue = 5f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
      repeatMode = RepeatMode.Reverse
    ),
    label = "idle_bob_y"
  )

  val activePointerOffsetY = if (isSpinning) 0f else idleBobDp

  Box(
    modifier = Modifier
      .size(286.dp)
      .testTag("spin_wheel_container"),
    contentAlignment = Alignment.Center
  ) {
    // Rotating 6-Segment Wheel
    Canvas(
      modifier = Modifier
        .size(260.dp)
        .padding(top = 12.dp)
    ) {
      val radius = size.minDimension / 2f
      val center = Offset(size.width / 2f, size.height / 2f)
      val arcTopLeft = Offset(center.x - radius, center.y - radius)
      val arcSize = Size(radius * 2f, radius * 2f)

      rotate(degrees = wheelRotationDegrees, pivot = center) {
        val sweep = SpinWheelGeometry.SWEEP_ANGLE

        // Draw 6 equal segments clockwise from top (-90 deg)
        SpinWheelGeometry.segments.forEach { segment ->
          val startAngle = -90f + segment.index * sweep
          drawArc(
            color = if (segment.isDarkAccent) SpinWedgeOdd else SpinWedgeEven,
            startAngle = startAngle,
            sweepAngle = sweep,
            useCenter = true,
            topLeft = arcTopLeft,
            size = arcSize
          )
        }

        // Gold radial dividers
        SpinWheelGeometry.segments.forEach { segment ->
          val dividerRad = Math.toRadians((-90f + segment.index * sweep).toDouble())
          val endX = center.x + (radius * cos(dividerRad)).toFloat()
          val endY = center.y + (radius * sin(dividerRad)).toFloat()
          drawLine(
            color = SpinGold,
            start = center,
            end = Offset(endX, endY),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
          )
        }

        // Segment labels oriented cleanly along each wedge center
        val labelPaint = Paint().apply {
          isAntiAlias = true
          textAlign = Paint.Align.CENTER
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
          textSize = 11.5.sp.toPx()
        }

        SpinWheelGeometry.segments.forEach { segment ->
          val midAngleDeg = -90f + segment.index * sweep + sweep / 2f
          val isRetry = segment.label == "RETRY"
          labelPaint.color = if (isRetry) TextMutedLight.toArgb() else PureBlack.toArgb()

          drawContext.canvas.nativeCanvas.save()
          drawContext.canvas.nativeCanvas.rotate(midAngleDeg + 90f, center.x, center.y)

          val lines = segment.shortLabel.split("\n")
          val textRadius = radius * 0.62f
          if (lines.size == 1) {
            drawContext.canvas.nativeCanvas.drawText(
              lines[0],
              center.x,
              center.y - textRadius,
              labelPaint
            )
          } else {
            drawContext.canvas.nativeCanvas.drawText(
              lines[0],
              center.x,
              center.y - textRadius - 6.dp.toPx(),
              labelPaint
            )
            drawContext.canvas.nativeCanvas.drawText(
              lines[1],
              center.x,
              center.y - textRadius + 8.dp.toPx(),
              labelPaint
            )
          }
          drawContext.canvas.nativeCanvas.restore()
        }

        // Gold edge rim & peg studs
        drawCircle(
          color = SpinGold,
          radius = radius,
          center = center,
          style = Stroke(width = 4.dp.toPx())
        )
        for (peg in 0 until 12) {
          val angleRad = Math.toRadians((-90f + peg * 30f).toDouble())
          val pegX = center.x + ((radius - 1.dp.toPx()) * cos(angleRad)).toFloat()
          val pegY = center.y + ((radius - 1.dp.toPx()) * sin(angleRad)).toFloat()
          drawCircle(
            color = SpinGoldDark,
            radius = 2.5.dp.toPx(),
            center = Offset(pegX, pegY)
          )
        }
      }

      // Stationary center gold cap
      drawCircle(
        color = PureWhite,
        radius = radius * 0.19f,
        center = center
      )
      drawCircle(
        color = SpinGold,
        radius = radius * 0.19f,
        center = center,
        style = Stroke(width = 2.5.dp.toPx())
      )
      drawCircle(
        color = SpinGold,
        radius = radius * 0.07f,
        center = center
      )
    }

    // Top Pointer pointing DOWN into the wheel
    Canvas(
      modifier = Modifier
        .align(Alignment.TopCenter)
        .offset(y = activePointerOffsetY.dp)
        .size(width = 32.dp, height = 34.dp)
        .testTag("spin_wheel_pointer")
    ) {
      val pivot = Offset(size.width / 2f, 6.dp.toPx())
      rotate(degrees = pointerFlickDegrees, pivot = pivot) {
        val pointerPath = Path().apply {
          moveTo(size.width * 0.16f, 4.dp.toPx())
          lineTo(size.width * 0.84f, 4.dp.toPx())
          lineTo(size.width * 0.50f, size.height - 2.dp.toPx())
          close()
        }
        drawPath(path = pointerPath, color = SpinGold)
        drawPath(
          path = pointerPath,
          color = PureBlack,
          style = Stroke(width = 2.dp.toPx())
        )
        drawCircle(
          color = SpinGoldDark,
          radius = 4.dp.toPx(),
          center = pivot
        )
      }
    }
  }
}

@Composable
private fun SpinResultCard(
  result: SpinWheelResult,
  copied: Boolean,
  onCopyCode: (String) -> Unit
) {
  if (result.isRetry) {
    Surface(
      color = SpinCardLight,
      shape = RoundedCornerShape(14.dp),
      border = BorderStroke(1.dp, SpinGold.copy(alpha = 0.5f)),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("spin_result_retry_card")
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Icon(
          imageVector = Icons.Default.Refresh,
          contentDescription = null,
          tint = SpinGoldDark,
          modifier = Modifier.size(30.dp)
        )
        Text(
          text = "No reward this time. Try again in 24 hours.",
          color = PureBlack,
          fontWeight = FontWeight.SemiBold,
          fontSize = 14.sp,
          textAlign = TextAlign.Center
        )
      }
    }
    return
  }

  val coupon = result.couponCode.orEmpty()
  Surface(
    color = LightGoldTint,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.5.dp, SpinGold),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("spin_result_win_card")
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Text(
        text = "You won ${result.label}",
        color = PureBlack,
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        textAlign = TextAlign.Center
      )

      if (coupon.isNotBlank()) {
        Surface(
          color = PureWhite,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, SpinGold),
          modifier = Modifier.fillMaxWidth()
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "COUPON CODE",
                color = TextSecondaryLight,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
              )
              Text(
                text = coupon,
                color = SpinGoldDark,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp
              )
            }

            Button(
              onClick = { onCopyCode(coupon) },
              shape = RoundedCornerShape(8.dp),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              colors = ButtonDefaults.buttonColors(
                containerColor = if (copied) Color(0xFF059669) else SpinGold,
                contentColor = if (copied) PureWhite else PureBlack
              ),
              modifier = Modifier
                .height(36.dp)
                .testTag("spin_copy_coupon_button")
            ) {
              Icon(
                imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                contentDescription = "Copy coupon code",
                modifier = Modifier.size(15.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = if (copied) "Copied" else "Copy",
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
              )
            }
          }
        }
      }

      if (!result.couponExpiresAt.isNullOrBlank()) {
        Text(
          text = "Expires: ${SpinWheelGeometry.formatReadableDate(result.couponExpiresAt)}",
          color = TextSecondaryLight,
          fontSize = 12.sp,
          textAlign = TextAlign.Center
        )
      }
    }
  }
}
