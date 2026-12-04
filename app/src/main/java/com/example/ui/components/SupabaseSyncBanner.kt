package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.supabase.RealtimeConnectionState
import com.example.data.supabase.SupabaseSyncStatus
import com.example.ui.theme.*

@Composable
fun SupabaseSyncBanner(
  syncStatus: SupabaseSyncStatus,
  realtimeState: RealtimeConnectionState,
  isConfigured: Boolean,
  onRefreshClick: () -> Unit,
  onConfigureClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier
) {
  AnimatedVisibility(
    visible = syncStatus is SupabaseSyncStatus.Syncing ||
      syncStatus is SupabaseSyncStatus.Error ||
      !isConfigured,
    enter = fadeIn() + expandVertically(),
    exit = fadeOut() + shrinkVertically(),
    modifier = modifier
  ) {
    when {
      !isConfigured -> {
        Surface(
          color = LightSurfaceVariant,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .border(1.dp, GoldPrimary.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.weight(1f)
            ) {
              Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = null,
                tint = GoldPrimary,
                modifier = Modifier.size(18.dp)
              )
              Column {
                Text(
                  text = "Offline Catalog Mode",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                  color = PureBlack
                )
                Text(
                  text = "Live website sync will resume automatically once connected.",
                  style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                  color = TextSecondaryLight
                )
              }
            }

            if (onConfigureClick != null) {
              TextButton(
                onClick = onConfigureClick,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
              ) {
                Text(
                  text = "Setup",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = GoldDark
                )
              }
            }
          }
        }
      }

      syncStatus is SupabaseSyncStatus.Syncing -> {
        Surface(
          color = LightGoldTint,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .border(1.dp, GoldPrimary.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              color = GoldPrimary,
              strokeWidth = 2.dp
            )
            Text(
              text = syncStatus.message,
              style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
              color = PureBlack,
              modifier = Modifier.weight(1f)
            )
          }
        }
      }

      syncStatus is SupabaseSyncStatus.Error -> {
        Surface(
          color = Color(0xFFFEF2F2),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .border(1.dp, RedDiscount.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.weight(1f)
            ) {
              Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = RedDiscount,
                modifier = Modifier.size(16.dp)
              )
              Text(
                text = "Sync error: ${syncStatus.message}",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = Color(0xFF991B1B),
                maxLines = 1
              )
            }

            Button(
              onClick = onRefreshClick,
              colors = ButtonDefaults.buttonColors(
                containerColor = RedDiscount
              ),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
              shape = RoundedCornerShape(6.dp),
              modifier = Modifier.height(28.dp)
            ) {
              Text(
                text = "Retry",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = PureWhite
              )
            }
          }
        }
      }
    }
  }
}

@Composable
fun SupabaseStatusChip(
  syncStatus: SupabaseSyncStatus,
  realtimeState: RealtimeConnectionState,
  isConfigured: Boolean,
  onRefreshClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  Row(
    modifier = modifier
      .clip(RoundedCornerShape(20.dp))
      .background(PureWhite)
      .border(1.dp, LightCardBorder, RoundedCornerShape(20.dp))
      .clickable { onRefreshClick() }
      .padding(horizontal = 10.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    when {
      !isConfigured -> {
        Icon(
          imageVector = Icons.Default.CloudOff,
          contentDescription = null,
          tint = TextSecondaryLight,
          modifier = Modifier.size(12.dp)
        )
        Text(
          text = "Offline Mode",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = TextSecondaryLight
        )
      }
      syncStatus is SupabaseSyncStatus.Syncing -> {
        CircularProgressIndicator(
          modifier = Modifier.size(10.dp),
          color = GoldPrimary,
          strokeWidth = 1.5.dp
        )
        Text(
          text = "Syncing...",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = GoldDark
        )
      }
      realtimeState is RealtimeConnectionState.Connected -> {
        Box(
          modifier = Modifier
            .size(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(GreenStock)
        )
        Text(
          text = "Live Synced",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
          color = Color(0xFF065F46)
        )
      }
      else -> {
        Icon(
          imageVector = Icons.Default.CloudDone,
          contentDescription = null,
          tint = GoldPrimary,
          modifier = Modifier.size(12.dp)
        )
        Text(
          text = "Store Synced",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
          color = PureBlack
        )
      }
    }

    Icon(
      imageVector = Icons.Default.Refresh,
      contentDescription = "Refresh",
      tint = TextSecondaryLight,
      modifier = Modifier.size(12.dp)
    )
  }
}
