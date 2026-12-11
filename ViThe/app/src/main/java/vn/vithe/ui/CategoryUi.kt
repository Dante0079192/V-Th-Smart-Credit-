package vn.vithe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.LocalGroceryStore
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import vn.vithe.domain.Category

val Category.icon: ImageVector
    get() = when (this) {
        Category.FOOD -> Icons.Default.Restaurant
        Category.GROCERY -> Icons.Default.LocalGroceryStore
        Category.ONLINE -> Icons.Default.ShoppingCart
        Category.SHOPPING -> Icons.Default.ShoppingBag
        Category.TRANSPORT -> Icons.Default.DirectionsCar
        Category.TRAVEL -> Icons.Default.Flight
        Category.ENTERTAINMENT -> Icons.Default.Movie
        Category.DIGITAL -> Icons.Default.Subscriptions
        Category.BILLS -> Icons.Default.Receipt
        Category.HEALTH -> Icons.Default.LocalHospital
        Category.EDUCATION -> Icons.Default.School
        Category.INSURANCE -> Icons.Default.HealthAndSafety
        Category.WALLET -> Icons.Default.AccountBalanceWallet
        Category.OTHER -> Icons.Default.MoreHoriz
    }

/** Biểu tượng danh mục trong vòng tròn màu nhạt. */
@Composable
fun CategoryBadge(category: Category, size: Dp = 36.dp) {
    // Màu danh mục trên nền tối được làm sáng lên để biểu tượng không chìm
    val base = Color(category.color)
    val color = if (isDarkUi) androidx.compose.ui.graphics.lerp(base, Color.White, 0.25f) else base
    Box(
        Modifier.size(size).clip(androidx.compose.foundation.shape.RoundedCornerShape(size * 0.32f))
            .background(color.copy(alpha = if (isDarkUi) 0.2f else 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(category.icon, category.label, tint = color, modifier = Modifier.size(size * 0.52f))
    }
}
