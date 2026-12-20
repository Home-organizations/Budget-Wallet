package com.example.ui.chat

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
import com.example.data.ai.DEFAULT_GEMINI_MODEL
import com.example.data.local.BudgetSummary
import com.example.data.local.ChatMessageEntity
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.TABULAR_NUMS
import com.example.ui.viewmodel.ChatSendState
import com.example.util.formatCurrency
import com.example.util.formatPercent

@Composable
fun ChatScreen(
    summary: BudgetSummary?,
    messages: List<ChatMessageEntity>,
    sendState: ChatSendState,
    onSendMessage: (String) -> Unit,
    onClearHistory: () -> Unit,
    hasGeminiApiKey: Boolean,
    geminiModel: String = DEFAULT_GEMINI_MODEL,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header + Live Mini Status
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
                                text = if (hasGeminiApiKey) {
                                    "متصل مباشرة عبر Gemini API ($geminiModel)"
                                } else {
                                    "تحكم مباشر في الأرقام والبنود داخل قاعدة الجهاز"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (messages.isNotEmpty()) {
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
                    val statusColor = if (summary.isDeficit) AsserTheme.colors.deficit else AsserTheme.colors.surplus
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
                            Text(
                                text = "الدخل: ${formatCurrency(summary.totalIncome)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "الالتزامات: ${formatCurrency(summary.totalCommitments)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${if (summary.isDeficit) "عجز" else "فائض"}: ${formatCurrency(summary.surplusOrDeficit, showPositiveSign = true)} (${formatPercent(summary.ratioPercent)})",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                                fontWeight = FontWeight.Bold,
                                color = statusColor
                            )
                        }
                    }
                }
            }
        }

        BudgetChatPanel(
            messages = messages,
            sendState = sendState,
            onSendMessage = onSendMessage,
            hasGeminiApiKey = hasGeminiApiKey,
            onOpenSettings = onOpenSettings,
            modifier = Modifier.weight(1f)
        )
    }
}
