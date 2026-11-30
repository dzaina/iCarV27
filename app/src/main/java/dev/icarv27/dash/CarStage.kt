package dev.icarv27.dash

import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Официальные цвета кузова (+ региональный оливковый).
 * Все наборы сцен лежат в APK (`assets/cards`). Лишние можно скрыть в настройках.
 */
enum class BodyColor(
    val title: String,
    val swatch: Color,
    val bodyRes: Int,
    val official: Boolean,
    val slug: String,
) {
    Olive("Tactical Green", Color(0xFF8A9A4A), R.drawable.body_olive, official = false, slug = "olive"),
    KhakiWhite("Khaki White", Color(0xFFF2EDE3), R.drawable.body_khaki_white, official = true, slug = "khaki_white"),
    CarbonBlack("New Carbon Crystal Black", Color(0xFF1A1C1F), R.drawable.body_carbon_black, official = true, slug = "carbon_black"),
    MetallicSilver("Metallic Silver", Color(0xFFC5CCD3), R.drawable.body_metallic_silver, official = true, slug = "metallic_silver"),
    PorcelainGrey("Porcelain Grey", Color(0xFF9AA0A6), R.drawable.body_porcelain_grey, official = true, slug = "porcelain_grey"),
    PorcelainBlue("Porcelain Blue", Color(0xFF7E8B96), R.drawable.body_porcelain_blue, official = true, slug = "porcelain_blue"),
    LightCamel("Light Camel", Color(0xFFC4B59A), R.drawable.body_light_camel, official = true, slug = "light_camel"),
    DesertYellow("Desert Yellow", Color(0xFFC9A24A), R.drawable.body_desert_yellow, official = true, slug = "desert_yellow"),
    ;

    companion object {
        fun fromIndex(index: Int): BodyColor =
            entries.getOrElse(index.coerceIn(0, entries.lastIndex)) { Olive }
    }
}

/**
 * Режимы движения → фон сцены.
 *
 * Коды [fromAdapter] — черновой маппинг FUNCTION_DRIVE_MODE (0xA028) /
 * FUNCTION_DRIVE_MODE_VCU (0xA02A). Уточним по живым значениям на голове.
 * Пока сигнал не пришёл — [Comfort] (типичный режим на телеметрии).
 */
enum class DriveMode(
    val title: String,
    val backgroundRes: Int,
    val accent: Color,
    val cardRes: Int,
    val fileKey: String,
) {
    Eco("Эко", R.drawable.mode_eco, Color(0xFF2EE59D), R.drawable.card_olive_eco, "eco"),
    Comfort("Комфорт", R.drawable.mode_comfort, Color(0xFF3B82F6), R.drawable.card_olive_comfort, "comfort"),
    Sport("Спорт", R.drawable.mode_sport, Color(0xFFEF4444), R.drawable.card_olive_sport, "sport"),
    Individual("Индивидуальный", R.drawable.mode_individual, Color(0xFFA855F7), R.drawable.card_olive_individual, "individual"),
    Snow("Скользкая", R.drawable.mode_snow, Color(0xFF7DD3FC), R.drawable.card_olive_snow, "snow"),
    Mud("Грязно", R.drawable.mode_mud, Color(0xFFF59E0B), R.drawable.card_olive_mud, "mud"),
    /** Карточка/фон для оверлея «тихоход», не код 0xA028. */
    Loose("Грунт", R.drawable.mode_loose, Color(0xFFF59E0B), R.drawable.card_olive_loose, "loose"),
    Sand("Рыхло", R.drawable.mode_sand, Color(0xFFF59E0B), R.drawable.card_olive_sand, "sand"),
    Uneven("Бугристо", R.drawable.mode_uneven, Color(0xFFF59E0B), R.drawable.card_olive_uneven, "uneven"),
    /** Оверлей «брод», не код 0xA028. */
    Wade("Брод", R.drawable.mode_wade, Color(0xFF7DD3FC), R.drawable.card_olive_wade, "wade"),
    AllTerrain("Все дороги", R.drawable.mode_all_terrain, Color(0xFF94A3B8), R.drawable.card_olive_all_terrain, "all_terrain"),
    OffroadCruise("Внедорожный круиз", R.drawable.mode_offroad_cruise, Color(0xFFFBBF24), R.drawable.card_olive_offroad_cruise, "offroad_cruise"),
    ;

    companion object {
        /**
         * FUNCTION_DRIVE_MODE 0xA028 — подтверждено на голове 20.11.2026.
         * Брод / тихоход / HDC — отдельные тумблеры, сюда не входят.
         */
        fun fromAdapter(code: Int?): DriveMode {
            if (code == null) return Comfort
            return when (code) {
                1 -> Eco
                2 -> Comfort
                3 -> Sport
                4 -> Individual
                5 -> Snow
                6 -> AllTerrain
                7 -> Mud
                8 -> Sand
                9 -> Uneven
                // иногда OEM шлёт 0 как «нет / comfort»
                0 -> Comfort
                else -> Comfort
            }
        }
    }
}

@Composable
fun CarStage(
    mode: DriveMode,
    color: BodyColor,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Box(
        modifier.aspectRatio(16f / 10f),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Crossfade(
            targetState = color to mode,
            animationSpec = tween(320),
            label = "sceneCard",
        ) { (paint, current) ->
            val file = CardPacks.sceneFile(context, paint, current)
            val downloaded by produceState<ImageBitmap?>(null, file?.absolutePath, file?.lastModified()) {
                value = if (file == null) {
                    null
                } else {
                    withContext(Dispatchers.IO) {
                        BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                    }
                }
            }
            val scene = downloaded
            if (scene != null) {
                Image(
                    bitmap = scene,
                    contentDescription = "iCAR V27, ${paint.title}, ${current.title}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else if (paint == BodyColor.Olive) {
                Image(
                    painter = painterResource(current.cardRes),
                    contentDescription = "iCAR V27, ${paint.title}, ${current.title}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                // Ассеты ещё распаковываются в фоне — пока тёмный кадр.
                Box(Modifier.fillMaxSize().background(Color(0xFF12161C)))
            }
        }
    }
}
