package com.damascusproperty.app.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.damascusproperty.app.domain.SortMode
import com.damascusproperty.app.domain.parseTime
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val LocalStr = staticCompositionLocalOf { Str(true) }

/** Bilingual UI strings (Arabic default, English). Digits are Western, as on Syrian ads. */
class Str(val ar: Boolean) {
    fun t(en: String, arText: String) = if (ar) arText else en

    private val nf = NumberFormat.getIntegerInstance(Locale.US)
    fun n(v: Number?) = if (v == null) "—" else nf.format(v.toLong())

    fun money(v: Double?, cur: String?): String {
        if (v == null) return t("Price not stated", "السعر غير مذكور")
        return when (cur) {
            "USD" -> "$" + nf.format(v.toLong())
            "SYP" -> nf.format(v.toLong()) + t(" SYP", " ل.س")
            else -> nf.format(v.toLong()) + t(" (currency not stated)", " (العملة غير مذكورة)")
        }
    }

    fun compact(v: Double?, cur: String = "USD"): String {
        if (v == null) return "—"
        val s = when {
            v >= 1_000_000 -> String.format(Locale.US, "%.1fM", v / 1_000_000).replace(".0M", "M")
            v >= 1_000 -> String.format(Locale.US, "%.0fK", v / 1_000)
            else -> nf.format(v.toLong())
        }
        return if (cur == "USD") "$$s" else s + t(" SYP", " ل.س")
    }

    fun date(iso: String?): String {
        val ms = parseTime(iso)
        if (ms == 0L) return "—"
        return DateTimeFormatter.ofPattern("d MMM yyyy", if (ar) Locale("ar") else Locale.ENGLISH)
            .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms))
    }

    fun relative(iso: String?): String {
        val ms = parseTime(iso)
        if (ms == 0L) return "—"
        val d = ((System.currentTimeMillis() - ms) / 86_400_000L).toInt()
        val h = ((System.currentTimeMillis() - ms) / 3_600_000L).toInt()
        return when {
            h < 1 -> t("just now", "الآن")
            h < 24 -> t("${h}h ago", "قبل $h ساعة")
            d == 1 -> t("yesterday", "أمس")
            d < 30 -> t("$d days ago", "قبل $d يوم")
            d < 365 -> t("${d / 30} months ago", "قبل ${d / 30} شهر")
            else -> date(iso)
        }
    }

    val notAvailable get() = t("Not available", "غير متوفر")

    fun sort(m: SortMode) = when (m) {
        SortMode.NEWEST -> t("Newest", "الأحدث")
        SortMode.PRICE_ASC -> t("Lowest price", "الأقل سعراً")
        SortMode.PRICE_DESC -> t("Highest price", "الأعلى سعراً")
        SortMode.AREA_DESC -> t("Largest", "الأكبر مساحة")
        SortMode.PPM2_ASC -> t("Lowest price/m²", "أقل سعر للمتر")
        SortMode.PPM2_DESC -> t("Highest price/m²", "أعلى سعر للمتر")
        SortMode.COMPLETE -> t("Most complete info", "الأكمل معلومات")
    }

    fun floor(f: Double?, label: String? = null): String {
        val base = when (val v = f?.toInt()) {
            null -> null
            -1 -> t("Basement", "قبو")
            0 -> t("Ground floor", "أرضي")
            else -> t("Floor $v", "الطابق $v")
        }
        val l = when (label) {
            "last" -> t("top floor", "أخير")
            "roof" -> t("roof", "روف")
            "duplex" -> t("duplex", "دوبلكس")
            else -> null
        }
        return listOfNotNull(base, l).joinToString(" · ").ifEmpty { notAvailable }
    }

    fun yesNo(b: Boolean?) = when (b) { true -> t("Yes", "نعم"); false -> t("No", "لا"); null -> notAvailable }

    fun furnished(v: String?) = when (v) {
        "yes", "true" -> t("Furnished", "مفروشة"); "no", "false" -> t("Unfurnished", "غير مفروشة")
        "optional" -> t("With or without furniture", "مع أو بدون فرش"); else -> notAvailable
    }

    fun owner(v: String?) = when (v) { "owner" -> t("Direct owner", "المالك مباشرة"); "agent" -> t("Real-estate agent", "مكتب عقاري"); else -> notAvailable }
    fun occupancy(v: String?) = when (v) { "new" -> t("New, never occupied", "جديد لم يُسكن"); "occupied" -> t("Previously occupied", "مسكون سابقاً"); else -> notAvailable }
    fun construction(v: String?) = when (v) { "stone" -> t("Stone", "حجر"); "concrete" -> t("Reinforced concrete", "بيتون مسلح"); "traditional" -> t("Traditional (Arabic house)", "بيت عربي تقليدي"); else -> notAvailable }
    fun permit(v: String?) = when (v) { "licensed" -> t("Licensed (stated)", "مرخص (حسب المعلن)"); "none" -> t("Unlicensed (stated)", "غير مرخص (حسب المعلن)"); else -> notAvailable }

    fun orientation(v: String?): String {
        if (v.isNullOrEmpty()) return notAvailable
        return v.map { c ->
            when (c) { 'S' -> t("South", "قبلي"); 'N' -> t("North", "شمالي"); 'E' -> t("East", "شرقي"); 'W' -> t("West", "غربي"); else -> c.toString() }
        }.joinToString(if (ar) " و" else " / ")
    }

    fun platform(p: String?) = when (p) {
        "telegram" -> "Telegram"; "facebook" -> "Facebook"; "manual" -> t("Manual import", "إدخال يدوي")
        "website" -> t("Website", "موقع"); else -> p ?: "—"
    }

    fun src(s: String?) = when (s) {
        "verified" -> t("Verified", "موثّق")
        "admin" -> t("Corrected by admin", "مصحّح من الإدارة")
        "ai" -> t("Extracted by AI from the ad", "مستخرج آلياً من الإعلان")
        else -> t("Seller-provided", "حسب المعلن")
    }

    fun flag(code: String) = when (code) {
        "advance_payment" -> t("Asks for money before viewing — be careful", "يطلب دفعة قبل المعاينة — انتبه")
        "abroad_owner" -> t("Owner abroad asking for a transfer — be careful", "مالك خارج البلد ويطلب تحويلاً — انتبه")
        "price_far_below_area" -> t("Price per m² far below the area's median", "سعر المتر أقل بكثير من وسطي المنطقة")
        "price_far_above_area" -> t("Price per m² far above the area's median", "سعر المتر أعلى بكثير من وسطي المنطقة")
        "photos_used_elsewhere" -> t("The same photos appear in an ad for another location", "نفس الصور ظهرت في إعلان لموقع آخر")
        "conflicting_details" -> t("Ads for this property disagree on key details", "الإعلانات المرتبطة تختلف في تفاصيل أساسية")
        "very_little_information" -> t("Very little information", "معلومات قليلة جداً")
        else -> code
    }

    fun why(code: String) = when (code) {
        "same_photos" -> t("Same photos", "نفس الصور"); "similar_photos" -> t("Similar photos", "صور متشابهة")
        "possibly_similar_photos" -> t("Possibly similar photos", "صور قد تكون متشابهة")
        "same_description" -> t("Same description", "نفس الوصف"); "very_similar_description" -> t("Very similar description", "وصف متشابه جداً")
        "similar_description" -> t("Similar description", "وصف متشابه"); "same_area" -> t("Same area", "نفس المساحة")
        "close_area" -> t("Close area", "مساحة قريبة"); "same_rooms" -> t("Same rooms", "نفس عدد الغرف")
        "same_floor" -> t("Same floor", "نفس الطابق"); "same_neighborhood" -> t("Same neighborhood", "نفس الحي")
        "same_contact" -> t("Same contact number", "نفس رقم التواصل")
        "same_offer_number" -> t("Same listing number", "نفس رقم العرض"); "offer_number" -> t("different listing number", "رقم عرض مختلف"); "close_price" -> t("Close price", "سعر قريب")
        "neighborhood" -> t("different neighborhood", "حي مختلف"); "area" -> t("different area", "مساحة مختلفة")
        "rooms" -> t("different rooms", "عدد غرف مختلف"); "floor" -> t("different floor", "طابق مختلف"); "type" -> t("different type", "نوع مختلف")
        else -> code
    }

    fun field(f: String) = when (f) {
        "type" -> t("Property type", "نوع العقار"); "gov" -> t("Governorate", "المحافظة"); "city" -> t("City / town", "المدينة / البلدة")
        "hood" -> t("Neighborhood", "الحي"); "sub" -> t("Area", "المنطقة"); "area" -> t("Total area", "المساحة الكلية")
        "area_net" -> t("Net area", "المساحة الصافية"); "land_area" -> t("Land area", "مساحة الأرض"); "beds" -> t("Bedrooms", "غرف النوم")
        "baths" -> t("Bathrooms", "الحمامات"); "living" -> t("Living rooms", "الصالونات"); "kitchen" -> t("Kitchen", "المطبخ")
        "kitchen_kind" -> t("Kitchen type", "نوع المطبخ"); "floor" -> t("Floor", "الطابق"); "floor_label" -> t("Floor note", "ملاحظة الطابق")
        "floors_total" -> t("Building floors", "عدد طوابق البناء"); "age" -> t("Building age", "عمر البناء"); "balconies" -> t("Balconies", "البرندات")
        "garden" -> t("Garden", "حديقة"); "garage" -> t("Garage", "كراج"); "elevator" -> t("Elevator", "مصعد"); "storage" -> t("Storage room", "سقيفة / غرفة خدمة")
        "furnished" -> t("Furnished", "الفرش"); "occupancy" -> t("New or occupied", "جديد أم مسكون"); "finish" -> t("Finishing", "الإكساء")
        "construction" -> t("Construction", "نوع البناء"); "heating" -> t("Heating", "تدفئة"); "cooling" -> t("Cooling", "تكييف")
        "electricity" -> t("Electricity", "الكهرباء / الأمبيرات"); "solar" -> t("Solar energy", "طاقة شمسية"); "water" -> t("Water", "المياه")
        "internet" -> t("Internet", "إنترنت"); "view" -> t("View", "إطلالة"); "lighting" -> t("Natural light", "إضاءة طبيعية")
        "orientation" -> t("Orientation", "الاتجاه"); "deed" -> t("Ownership deed", "نوع الملكية"); "permit" -> t("Building permit", "رخصة البناء")
        "legal_notes" -> t("Legal notes from the ad", "ملاحظات قانونية من الإعلان"); "negotiable" -> t("Negotiable", "قابل للتفاوض")
        "ppm2_quoted" -> t("Price per m² (stated)", "سعر المتر (مذكور)"); "owner" -> t("Advertiser", "المعلن")
        "seller" -> t("Seller / agent name", "اسم البائع / الوسيط"); "agency" -> t("Agency", "المكتب"); "phones" -> t("Phone", "الهاتف")
        "whatsapp" -> "WhatsApp"; "telegram" -> "Telegram"; "price" -> t("Price", "السعر"); "images" -> t("Photos", "الصور")
        "location" -> t("Location", "الموقع")
        else -> f
    }
}
