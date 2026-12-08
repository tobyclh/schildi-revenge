package chat.schildi.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.jetbrains.compose.resources.Font
import shire.res.generated.resources.Inter_VariableFont
import shire.res.generated.resources.NotoColorEmoji_Regular
import shire.res.generated.resources.OpenMonoKinky_Bold
import shire.res.generated.resources.OpenMonoKinky_BoldItalic
import shire.res.generated.resources.OpenMonoKinky_Italic
import shire.res.generated.resources.OpenMonoKinky_Medium
import shire.res.generated.resources.OpenMonoKinky_Regular
import shire.res.generated.resources.OpenMonoKinky_SemiBold
import shire.res.generated.resources.Res

expect fun platformSupportsColorVectorFonts(): Boolean

@Composable
fun rememberScFontFamily(): FontFamily {
    val regular = Font(Res.font.OpenMonoKinky_Regular)
    val medium = Font(Res.font.OpenMonoKinky_Medium, weight = FontWeight.Medium)
    val semiBold = Font(Res.font.OpenMonoKinky_SemiBold, weight = FontWeight.SemiBold)
    val bold = Font(Res.font.OpenMonoKinky_Bold, weight = FontWeight.Bold)
    val italic = Font(Res.font.OpenMonoKinky_Italic, style = FontStyle.Italic)
    val boldItalic = Font(Res.font.OpenMonoKinky_BoldItalic, weight = FontWeight.Bold, style = FontStyle.Italic)
    return remember(regular, medium, semiBold, bold, italic, boldItalic) {
        FontFamily(regular, medium, semiBold, bold, italic, boldItalic)
    }
}

@Composable
fun rememberEmojiFontFamily(): FontFamily {
    // Check if emoji font is supported
    if (!platformSupportsColorVectorFonts()) {
        return interFontFamily()
    }
    // Prioritize emoji font over inter
    val interFont = Font(Res.font.Inter_VariableFont)
    val emojiFont = Font(Res.font.NotoColorEmoji_Regular)
    return remember(interFont, emojiFont) { FontFamily(emojiFont, interFont) }
}

@Composable
private fun interFontFamily(): FontFamily {
    val interFont = Font(Res.font.Inter_VariableFont)
    return remember(interFont) { FontFamily(interFont) }
}
