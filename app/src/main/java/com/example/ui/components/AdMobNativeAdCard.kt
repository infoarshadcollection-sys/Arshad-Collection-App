package com.example.ui.components

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.GoldDark
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.LightGoldTint
import com.example.ui.theme.LightSurfaceVariant
import com.example.ui.theme.PureBlack
import com.example.util.AdMobInterstitialManager
import com.example.util.AdMobNativeAdManager
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView

/**
 * Remembers and manages the lifecycle of a single AdMob [NativeAd].
 *
 * - Waits until MobileAds SDK initialization completes on physical devices.
 * - Returns `null` while loading, if loading fails, or on emulator sandboxes so
 *   the caller can completely hide the ad container without leaving blank gaps.
 * - Destroys any loaded [NativeAd] and cancels pending callbacks on composition
 *   disposal or lifecycle destruction to prevent memory leaks.
 */
@Composable
fun rememberArshadNativeAd(
  adUnitId: String = AdMobNativeAdManager.resolveAdUnitId()
): NativeAd? {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val isEmulator = remember { AdMobInterstitialManager.isEmulatorDevice() }
  val isSdkInitialized by AdMobInterstitialManager.isSdkInitialized.collectAsState()

  var nativeAd by remember(adUnitId) { mutableStateOf<NativeAd?>(null) }

  DisposableEffect(context, lifecycleOwner, adUnitId, isEmulator, isSdkInitialized) {
    if (isEmulator || !isSdkInitialized) {
      nativeAd?.let { previous ->
        try {
          previous.destroy()
        } catch (_: Throwable) {
        }
      }
      nativeAd = null
      return@DisposableEffect onDispose {}
    }

    val loadHandle = AdMobNativeAdManager.loadNativeAd(
      context = context,
      adUnitId = adUnitId,
      onLoaded = { loaded ->
        // Destroy any older instance before replacing
        val previous = nativeAd
        if (previous != null && previous !== loaded) {
          try {
            previous.destroy()
          } catch (_: Throwable) {
          }
        }
        nativeAd = loaded
      },
      onFailed = {
        // Hide ad container gracefully on load failure
        nativeAd = null
      }
    )

    val lifecycleObserver = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_DESTROY) {
        loadHandle.cancelAndDestroy()
        nativeAd?.let { active ->
          try {
            active.destroy()
          } catch (_: Throwable) {
          }
        }
        nativeAd = null
      }
    }
    lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

    onDispose {
      lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
      loadHandle.cancelAndDestroy()
      nativeAd?.let { active ->
        try {
          active.destroy()
        } catch (_: Throwable) {
        }
      }
      nativeAd = null
    }
  }

  return nativeAd
}

/**
 * Renders a loaded AdMob [NativeAd] inside a Material 3 luxury card matching
 * Arshad Collection's White, Black, and Elegant Gold theme.
 *
 * Uses Google Mobile Ads' required [NativeAdView] asset bindings for:
 * - "Ad" attribution badge
 * - Advertiser icon ([NativeAdView.iconView])
 * - Headline ([NativeAdView.headlineView])
 * - Body copy ([NativeAdView.bodyView])
 * - Gold Call-To-Action button ([NativeAdView.callToActionView])
 */
@Composable
fun ArshadNativeAdCard(
  nativeAd: NativeAd,
  modifier: Modifier = Modifier
) {
  val surfaceColor = MaterialTheme.colorScheme.surface.toArgb()
  val headlineColor = MaterialTheme.colorScheme.onSurface.toArgb()
  val bodyColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
  val ctaBackgroundColor = GoldPrimary.toArgb()
  val ctaTextColor = PureBlack.toArgb()
  val badgeBackgroundColor = LightGoldTint.toArgb()
  val badgeTextColor = GoldDark.toArgb()
  val badgeStrokeColor = GoldPrimary.copy(alpha = 0.5f).toArgb()
  val iconBackgroundColor = LightSurfaceVariant.toArgb()

  var activeNativeAdView by remember { mutableStateOf<NativeAdView?>(null) }

  DisposableEffect(Unit) {
    onDispose {
      activeNativeAdView?.let { adView ->
        try {
          adView.destroy()
        } catch (_: Throwable) {
        }
      }
      activeNativeAdView = null
    }
  }

  Card(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp)
      .wrapContentHeight()
      .testTag("home_native_ad_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f)),
    shape = RoundedCornerShape(14.dp),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
  ) {
    AndroidView(
      modifier = Modifier
        .fillMaxWidth()
        .wrapContentHeight(),
      factory = { ctx ->
        createArshadNativeAdView(
          context = ctx,
          surfaceColor = surfaceColor,
          headlineColor = headlineColor,
          bodyColor = bodyColor,
          ctaBackgroundColor = ctaBackgroundColor,
          ctaTextColor = ctaTextColor,
          badgeBackgroundColor = badgeBackgroundColor,
          badgeTextColor = badgeTextColor,
          badgeStrokeColor = badgeStrokeColor,
          iconBackgroundColor = iconBackgroundColor
        ).also { created ->
          activeNativeAdView = created
          bindArshadNativeAdView(created, nativeAd)
        }
      },
      update = { view ->
        if (view.tag !== nativeAd) {
          bindArshadNativeAdView(view, nativeAd)
        }
      }
    )
  }
}

internal fun createArshadNativeAdView(
  context: Context,
  surfaceColor: Int,
  headlineColor: Int,
  bodyColor: Int,
  ctaBackgroundColor: Int,
  ctaTextColor: Int,
  badgeBackgroundColor: Int,
  badgeTextColor: Int,
  badgeStrokeColor: Int,
  iconBackgroundColor: Int
): NativeAdView {
  fun dp(value: Float): Int = TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_DIP,
    value,
    context.resources.displayMetrics
  ).toInt()

  val nativeAdView = NativeAdView(context).apply {
    layoutParams = ViewGroup.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      ViewGroup.LayoutParams.WRAP_CONTENT
    )
    setBackgroundColor(surfaceColor)
  }

  val rootColumn = LinearLayout(context).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(16f), dp(14f), dp(16f), dp(16f))
    layoutParams = ViewGroup.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      ViewGroup.LayoutParams.WRAP_CONTENT
    )
  }

  // Attribution row with required "Ad" badge (top-right corner remains clear for SDK AdChoices icon)
  val attributionRow = LinearLayout(context).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    layoutParams = LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      ViewGroup.LayoutParams.WRAP_CONTENT
    )
  }

  val adBadge = TextView(context).apply {
    tag = "native_ad_badge"
    text = "Ad"
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
    setTypeface(typeface, Typeface.BOLD)
    setTextColor(badgeTextColor)
    isClickable = false
    isFocusable = false
    setPadding(dp(8f), dp(2f), dp(8f), dp(2f))
    background = GradientDrawable().apply {
      shape = GradientDrawable.RECTANGLE
      cornerRadius = dp(4f).toFloat()
      setColor(badgeBackgroundColor)
      setStroke(dp(1f), badgeStrokeColor)
    }
    contentDescription = "Sponsored Advertisement"
  }
  attributionRow.addView(adBadge)
  rootColumn.addView(attributionRow)

  // Media icon + headline/body row
  val contentRow = LinearLayout(context).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    layoutParams = LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply {
      topMargin = dp(10f)
    }
  }

  val iconView = ImageView(context).apply {
    tag = "native_ad_icon"
    scaleType = ImageView.ScaleType.CENTER_CROP
    clipToOutline = true
    background = GradientDrawable().apply {
      shape = GradientDrawable.RECTANGLE
      cornerRadius = dp(10f).toFloat()
      setColor(iconBackgroundColor)
    }
    layoutParams = LinearLayout.LayoutParams(dp(48f), dp(48f)).apply {
      marginEnd = dp(12f)
    }
    contentDescription = "Advertiser Icon"
  }
  contentRow.addView(iconView)

  val textColumn = LinearLayout(context).apply {
    orientation = LinearLayout.VERTICAL
    layoutParams = LinearLayout.LayoutParams(
      0,
      ViewGroup.LayoutParams.WRAP_CONTENT,
      1f
    )
  }

  val headlineView = TextView(context).apply {
    tag = "native_ad_headline"
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
    setTypeface(typeface, Typeface.BOLD)
    setTextColor(headlineColor)
    maxLines = 2
    ellipsize = TextUtils.TruncateAt.END
    layoutParams = LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      ViewGroup.LayoutParams.WRAP_CONTENT
    )
  }
  textColumn.addView(headlineView)

  val bodyView = TextView(context).apply {
    tag = "native_ad_body"
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
    setTextColor(bodyColor)
    maxLines = 2
    ellipsize = TextUtils.TruncateAt.END
    setLineSpacing(dp(2f).toFloat(), 1.0f)
    layoutParams = LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply {
      topMargin = dp(4f)
    }
  }
  textColumn.addView(bodyView)

  contentRow.addView(textColumn)
  rootColumn.addView(contentRow)

  // Call-to-action button (48dp min touch target, Elegant Gold background + Black bold label)
  val ctaButton = Button(context).apply {
    tag = "native_ad_cta"
    isAllCaps = false
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
    setTypeface(typeface, Typeface.BOLD)
    setTextColor(ctaTextColor)
    minHeight = dp(48f)
    minimumHeight = dp(48f)
    stateListAnimator = null
    background = GradientDrawable().apply {
      shape = GradientDrawable.RECTANGLE
      cornerRadius = dp(10f).toFloat()
      setColor(ctaBackgroundColor)
    }
    setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
    layoutParams = LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply {
      topMargin = dp(12f)
    }
  }
  rootColumn.addView(ctaButton)

  nativeAdView.addView(rootColumn)

  // Register asset views with Google Mobile Ads NativeAdView
  nativeAdView.iconView = iconView
  nativeAdView.headlineView = headlineView
  nativeAdView.bodyView = bodyView
  nativeAdView.callToActionView = ctaButton

  // Store bound nativeAd in tag to avoid redundant re-binding
  return nativeAdView
}

private fun bindArshadNativeAdView(
  nativeAdView: NativeAdView,
  nativeAd: NativeAd
) {
  bindArshadNativeAdAssets(
    nativeAdView = nativeAdView,
    headline = nativeAd.headline.orEmpty(),
    body = nativeAd.body,
    iconDrawable = nativeAd.icon?.drawable,
    callToAction = nativeAd.callToAction
  )
  nativeAdView.tag = nativeAd
  nativeAdView.setNativeAd(nativeAd)
}

internal fun bindArshadNativeAdAssets(
  nativeAdView: NativeAdView,
  headline: String,
  body: String?,
  iconDrawable: android.graphics.drawable.Drawable?,
  callToAction: String?
) {
  val headlineView = nativeAdView.headlineView as? TextView
  val bodyView = nativeAdView.bodyView as? TextView
  val iconView = nativeAdView.iconView as? ImageView
  val ctaButton = nativeAdView.callToActionView as? Button

  headlineView?.text = headline

  if (body.isNullOrBlank()) {
    bodyView?.visibility = View.GONE
  } else {
    bodyView?.text = body
    bodyView?.visibility = View.VISIBLE
  }

  if (iconDrawable == null) {
    iconView?.visibility = View.GONE
  } else {
    iconView?.setImageDrawable(iconDrawable)
    iconView?.visibility = View.VISIBLE
  }

  if (callToAction.isNullOrBlank()) {
    ctaButton?.visibility = View.GONE
  } else {
    ctaButton?.text = callToAction
    ctaButton?.visibility = View.VISIBLE
  }
}
