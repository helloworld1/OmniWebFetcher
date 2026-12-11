package org.liberty.android.owf.ui.theme

import androidx.compose.ui.graphics.Color
import org.liberty.android.owf.domain.model.ResourceType

val TealPrimaryLight = Color(0xFF0E6B7B)
val TealOnPrimaryLight = Color(0xFFFFFFFF)
val TealPrimaryContainerLight = Color(0xFFB5ECFA)
val TealOnPrimaryContainerLight = Color(0xFF002026)

val SlateSecondaryLight = Color(0xFF4A6268)
val SlateOnSecondaryLight = Color(0xFFFFFFFF)
val SlateSecondaryContainerLight = Color(0xFFCDE7ED)
val SlateOnSecondaryContainerLight = Color(0xFF051F24)

val TealPrimaryDark = Color(0xFF81D4E8)
val TealOnPrimaryDark = Color(0xFF003640)
val TealPrimaryContainerDark = Color(0xFF004E5C)
val TealOnPrimaryContainerDark = Color(0xFFB5ECFA)

val SlateSecondaryDark = Color(0xFFB1CBD1)
val SlateOnSecondaryDark = Color(0xFF1C3439)
val SlateSecondaryContainerDark = Color(0xFF334B50)
val SlateOnSecondaryContainerDark = Color(0xFFCDE7ED)

data class TypeBadgeColors(
    val container: Color,
    val content: Color
)

fun badgeColorsFor(type: ResourceType, isDark: Boolean): TypeBadgeColors {
    return if (isDark) {
        when (type) {
            ResourceType.FAVICON -> TypeBadgeColors(Color(0xFF5C3D00), Color(0xFFFFDEA6))
            ResourceType.IMAGE -> TypeBadgeColors(Color(0xFF054B35), Color(0xFFA7F3D0))
            ResourceType.VIDEO -> TypeBadgeColors(Color(0xFF6B122B), Color(0xFFFFD9E0))
            ResourceType.AUDIO -> TypeBadgeColors(Color(0xFF6B2D0E), Color(0xFFFFD8C2))
            ResourceType.JAVASCRIPT -> TypeBadgeColors(Color(0xFF3D1D7A), Color(0xFFE5DEFF))
            ResourceType.HTML -> TypeBadgeColors(Color(0xFF143A75), Color(0xFFD6E3FF))
        }
    } else {
        when (type) {
            ResourceType.FAVICON -> TypeBadgeColors(Color(0xFFFEF3C7), Color(0xFF92400E))
            ResourceType.IMAGE -> TypeBadgeColors(Color(0xFFD1FAE5), Color(0xFF065F46))
            ResourceType.VIDEO -> TypeBadgeColors(Color(0xFFFFE4E6), Color(0xFF9F1239))
            ResourceType.AUDIO -> TypeBadgeColors(Color(0xFFFFEDD5), Color(0xFF9A3412))
            ResourceType.JAVASCRIPT -> TypeBadgeColors(Color(0xFFEDE9FE), Color(0xFF5B21B6))
            ResourceType.HTML -> TypeBadgeColors(Color(0xFFDBEAFE), Color(0xFF1E40AF))
        }
    }
}
