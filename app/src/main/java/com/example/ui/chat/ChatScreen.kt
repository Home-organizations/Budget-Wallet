package com.example.ui.chat

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ai.ParsedStatementPreview
import com.example.data.local.BudgetSummary
import com.example.data.local.ChatMessageEntity
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.TABULAR_NUMS
import com.example.ui.viewmodel.ChatSendState
import com.example.util.formatCurrency

@Composable
fun ChatScreen(
    summary: BudgetSummary?,
    messages: List<ChatMessageEntity>,
    sendState: ChatSendState,
    onSendMessage: (String) -> Unit,
    onClearHistory: () -> Unit,
    isFirebaseReady: Boolean = true,
    hasPersonalApiKey: Boolean = false,
    fallbackNotice: String? = null,
    onDismissFallbackNotice: () -> Unit = {},
    pendingPreviews: List<ParsedStatementPreview> = emptyList(),
    onAttachFile: (uri: Uri, mimeType: String, fileName: String) -> Unit = { _, _, _ -> },
    onApplyPreview: (ParsedStatementPreview) -> Unit = {},
    onDismissPreview: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header + Dual-Balance Live Mini Status
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, AsserTheme.colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = AsserTheme.colors.gold,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = "مساعد AsserWallet الذكي",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "مصدر الحقيقة: Kotlin/Room • يدعم تحليل كشوف NBE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (messages.isNotEmpty() || pendingPreviews.isNotEmpty()) {
                        IconButton(
                            onClick = onClearHistory,
                            modifier = Modifier.testTag("clear_chat_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteSweep,
                                contentDescription = "مسح سجل المحادثة",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (summary != null) {
                    val expectedColor = if (summary.isDeficit) AsserTheme.colors.deficit else AsserTheme.colors.surplus
                    val cashColor = if (summary.isCashDeficit) AsserTheme.colors.deficit else MaterialTheme.colorScheme.primary
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AsserTheme.colors.inputBackground,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "الوضع المتوقع",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatCurrency(summary.expectedBalance, showPositiveSign = true),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_NUMS),
                                    fontWeight = FontWeight.Bold,
                                    color = expectedColor
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "الوضع الفعلي الكاش",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatCurrency(summary.actualCashBalance, showPositiveSign = true),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_NUMS),
                                    fontWeight = FontWeight.Bold,
                                    color = cashColor
                                )
                            }
                        }
                    }
                }
            }
        }

        BudgetChatPanel(
            messages = messages,
            sendState = sendState,
            onSendMessage = onSendMessage,
            isFirebaseReady = isFirebaseReady,
            hasPersonalApiKey = hasPersonalApiKey,
            fallbackNotice = fallbackNotice,
            onDismissFallbackNotice = onDismissFallbackNotice,
            pendingPreviews = pendingPreviews,
            onAttachFile = onAttachFile,
            onApplyPreview = onApplyPreview,
            onDismissPreview = onDismissPreview,
            modifier = Modifier.weight(1f)
        )
    }
}
