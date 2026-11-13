package com.example.util

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppLanguage(val code: String, val displayName: String, val subtitle: String) {
  ENGLISH("en", "English", "Default language"),
  URDU("ur", "اردو", "قومی زبان"),
  ROMAN_URDU("roman_ur", "Roman Urdu", "Aasan Urdu alphabets")
}

object LocalizationManager {

  private const val PREF_KEY = "arshad_app_language"
  private val _currentLanguage = MutableStateFlow(AppLanguage.ENGLISH)
  val currentLanguage: StateFlow<AppLanguage> = _currentLanguage.asStateFlow()

  fun init(context: Context) {
    val prefs = context.getSharedPreferences("arshad_prefs", Context.MODE_PRIVATE)
    val savedCode = prefs.getString(PREF_KEY, AppLanguage.ENGLISH.code)
    _currentLanguage.value = AppLanguage.values().firstOrNull { it.code == savedCode } ?: AppLanguage.ENGLISH
  }

  fun setLanguage(context: Context, language: AppLanguage) {
    _currentLanguage.value = language
    val prefs = context.getSharedPreferences("arshad_prefs", Context.MODE_PRIVATE)
    prefs.edit().putString(PREF_KEY, language.code).apply()
  }

  private val translations: Map<String, Map<AppLanguage, String>> = mapOf(
    "nav_home" to mapOf(
      AppLanguage.ENGLISH to "Home",
      AppLanguage.URDU to "ہوم",
      AppLanguage.ROMAN_URDU to "Home"
    ),
    "nav_categories" to mapOf(
      AppLanguage.ENGLISH to "Categories",
      AppLanguage.URDU to "اقسام",
      AppLanguage.ROMAN_URDU to "Categories"
    ),
    "nav_search" to mapOf(
      AppLanguage.ENGLISH to "Search",
      AppLanguage.URDU to "تلاش",
      AppLanguage.ROMAN_URDU to "Search"
    ),
    "nav_cart" to mapOf(
      AppLanguage.ENGLISH to "Cart",
      AppLanguage.URDU to "ٹوکری",
      AppLanguage.ROMAN_URDU to "Cart"
    ),
    "nav_orders" to mapOf(
      AppLanguage.ENGLISH to "Orders",
      AppLanguage.URDU to "آرڈرز",
      AppLanguage.ROMAN_URDU to "Orders"
    ),
    "nav_account" to mapOf(
      AppLanguage.ENGLISH to "Account",
      AppLanguage.URDU to "اکاؤنٹ",
      AppLanguage.ROMAN_URDU to "Account"
    ),
    "search_hint" to mapOf(
      AppLanguage.ENGLISH to "Search luxury fashion, home textiles, abayas...",
      AppLanguage.URDU to "فیشن، بیڈ شیٹس، عبایا اور ثقافتی اشیاء تلاش کریں...",
      AppLanguage.ROMAN_URDU to "Shalwar Kameez, Bedsheets, Abaya talash karein..."
    ),
    "add_to_cart" to mapOf(
      AppLanguage.ENGLISH to "Add to Cart",
      AppLanguage.URDU to "ٹوکری میں ڈالیں",
      AppLanguage.ROMAN_URDU to "Cart mein shamil karein"
    ),
    "buy_now" to mapOf(
      AppLanguage.ENGLISH to "Buy Now",
      AppLanguage.URDU to "ابھی خریدیں",
      AppLanguage.ROMAN_URDU to "Abhi Khareedein"
    ),
    "order_again" to mapOf(
      AppLanguage.ENGLISH to "Order Again",
      AppLanguage.URDU to "دوبارہ آرڈر کریں",
      AppLanguage.ROMAN_URDU to "Dobara Order Karein"
    ),
    "download_invoice" to mapOf(
      AppLanguage.ENGLISH to "PDF Invoice",
      AppLanguage.URDU to "انوائس ڈاؤن لوڈ کریں",
      AppLanguage.ROMAN_URDU to "PDF Invoice"
    ),
    "track_order" to mapOf(
      AppLanguage.ENGLISH to "Track Shipment",
      AppLanguage.URDU to "شپمنٹ ٹریک کریں",
      AppLanguage.ROMAN_URDU to "Shipment Track Karein"
    ),
    "cod_available" to mapOf(
      AppLanguage.ENGLISH to "Cash on Delivery Available Nationwide",
      AppLanguage.URDU to "پورے پاکستان میں کیش آن ڈیلیوری دستیاب ہے",
      AppLanguage.ROMAN_URDU to "Pure Pakistan mein Cash on Delivery dastiyab hai"
    ),
    "free_delivery_notice" to mapOf(
      AppLanguage.ENGLISH to "Free Delivery on orders above Rs. 3,000",
      AppLanguage.URDU to "3,000 روپے سے زائد کے آرڈر پر مفت ڈیلیوری",
      AppLanguage.ROMAN_URDU to "Rs. 3,000 se barhay orders par Free Delivery"
    ),
    "delivery_days" to mapOf(
      AppLanguage.ENGLISH to "Delivery in 2 to 4 business days via TCS / Leopard",
      AppLanguage.URDU to "ٹی سی ایس / لیپرڈ کے ذریعے 2 سے 4 کاروباری دنوں میں ڈیلیوری",
      AppLanguage.ROMAN_URDU to "TCS / Leopard ke zariye 2-4 dinon mein delivery"
    ),
    "loyalty_points" to mapOf(
      AppLanguage.ENGLISH to "Loyalty Points",
      AppLanguage.URDU to "وفاداری پوائنٹس",
      AppLanguage.ROMAN_URDU to "Loyalty Points"
    ),
    "referral_rewards" to mapOf(
      AppLanguage.ENGLISH to "Referral Rewards",
      AppLanguage.URDU to "ریفرل انعامات",
      AppLanguage.ROMAN_URDU to "Referral Inamaat"
    ),
    "compare_products" to mapOf(
      AppLanguage.ENGLISH to "Compare Products",
      AppLanguage.URDU to "اشیاء کا موازنہ کریں",
      AppLanguage.ROMAN_URDU to "Products Compare Karein"
    ),
    "price_drop_alert" to mapOf(
      AppLanguage.ENGLISH to "Price Drop Alert",
      AppLanguage.URDU to "قیمت میں کمی کا الرٹ",
      AppLanguage.ROMAN_URDU to "Price Drop Alert"
    ),
    "in_stock_alert" to mapOf(
      AppLanguage.ENGLISH to "Back in Stock Alert",
      AppLanguage.URDU to "اسٹاک میں واپسی کا الرٹ",
      AppLanguage.ROMAN_URDU to "Stock Wapsi Alert"
    ),
    "gift_order" to mapOf(
      AppLanguage.ENGLISH to "This order is a gift",
      AppLanguage.URDU to "یہ آرڈر تحفہ ہے",
      AppLanguage.ROMAN_URDU to "Yeh order gift hai"
    ),
    "delivery_checker" to mapOf(
      AppLanguage.ENGLISH to "Check Delivery in Your Area",
      AppLanguage.URDU to "اپنے علاقے میں ڈیلیوری چیک کریں",
      AppLanguage.ROMAN_URDU to "Apne sheher mein delivery check karein"
    ),
    "in_stock" to mapOf(
      AppLanguage.ENGLISH to "In Stock",
      AppLanguage.URDU to "دستیاب ہے",
      AppLanguage.ROMAN_URDU to "In Stock"
    ),
    "out_of_stock" to mapOf(
      AppLanguage.ENGLISH to "Out of Stock",
      AppLanguage.URDU to "اسٹاک ختم ہے",
      AppLanguage.ROMAN_URDU to "Out of Stock"
    ),
    "recently_viewed" to mapOf(
      AppLanguage.ENGLISH to "Recently Viewed",
      AppLanguage.URDU to "حال ہی میں دیکھی گئیں",
      AppLanguage.ROMAN_URDU to "Recently Viewed"
    ),
    "recommendations" to mapOf(
      AppLanguage.ENGLISH to "Recommended For You",
      AppLanguage.URDU to "آپ کے لیے منتخب کردہ",
      AppLanguage.ROMAN_URDU to "Aap ke liye khas intikhab"
    ),
    "language_setting" to mapOf(
      AppLanguage.ENGLISH to "App Language",
      AppLanguage.URDU to "ایپ کی زبان",
      AppLanguage.ROMAN_URDU to "App ki Zaban"
    ),
    "appearance" to mapOf(
      AppLanguage.ENGLISH to "Theme & Appearance",
      AppLanguage.URDU to "تھیم اور ظاہری شکل",
      AppLanguage.ROMAN_URDU to "Theme aur Appearance"
    ),
    "privacy_controls" to mapOf(
      AppLanguage.ENGLISH to "Privacy Controls & Data",
      AppLanguage.URDU to "پرائیویسی اور ڈیٹا کے حقوق",
      AppLanguage.ROMAN_URDU to "Privacy aur Data Controls"
    )
  )

  fun string(key: String, lang: AppLanguage = _currentLanguage.value): String {
    return translations[key]?.get(lang) ?: translations[key]?.get(AppLanguage.ENGLISH) ?: key
  }
}

@Composable
fun localizedString(key: String): String {
  val currentLang by LocalizationManager.currentLanguage.collectAsState()
  return LocalizationManager.string(key, currentLang)
}
