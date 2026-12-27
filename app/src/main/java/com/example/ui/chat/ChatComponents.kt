package com.example.ui.chat

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.ParsedStatementPreview
import com.example.data.local.ChatMessageEntity
import com.example.data.local.formatYearMonthArabic
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.TABULAR_NUMS
import com.example.ui.viewmodel.ChatSendState
import com.example.util.formatCurrency

private val QUICK_PROMPTS = listOf(
    "لخّص الميزانية الحالية",
    "زود مصروف البيت 1000 ج",
    "عيّن حافز العمل 5000 ج",
    "أين أكبر بند صرف وكيف أغطي العجز؟"
)

@Composable
fun BudgetChatPanel(
    messages: List<ChatMessageEntity>,
    sendState: ChatSendState,
    onSendMessage: (String) -> Unit,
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
    val context = LocalContext.current
    var inputText by remember { mutableStateOf("") }
    var showAttachMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val isBusy = sendState is ChatSendState.Sending || sendState is ChatSendState.AnalyzingAttachment

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            val name = queryFileName(context, uri) ?: "statement_image.jpg"
            onAttachFile(uri, mime, name)
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: "application/pdf"
            val name = queryFileName(context, uri) ?: "bank_statement.pdf"
            onAttachFile(uri, mime, name)
        }
    }

    LaunchedEffect(messages.size, pendingPreviews.size) {
        val totalCount = messages.size + pendingPreviews.size
        if (totalCount > 0) {
            listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Fallback Model Notice Banner
        if (!fallbackNotice.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
                color = AsserTheme.colors.gold.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, AsserTheme.colors.gold.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = fallbackNotice,
                        style = MaterialTheme.typography.labelSmall,
                        color = AsserTheme.colors.gold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissFallbackNotice) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "إخفاء التنبيه",
                            tint = AsserTheme.colors.gold,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Message List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!isFirebaseReady && !hasPersonalApiKey) {
                item(key = "chat_firebase_notice") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = AsserTheme.colors.gold.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, AsserTheme.colors.gold.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "أضف مفتاح Gemini API الشخصي لتشغيل المساعد",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = AsserTheme.colors.gold
                            )
                            Text(
                                text = "لضمان خصوصيتك وعدم استهلاك وحدات أي شخص آخر: افتح (الإعدادات ← مفتاح Gemini الشخصي) وأدخل مفتاحك ليُحفظ مشفّراً على جهازك فقط.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (messages.isEmpty() && pendingPreviews.isEmpty()) {
                item(key = "chat_empty") {
                    ChatEmptyState()
                }
            }

            items(
                items = messages,
                key = { it.id }
            ) { message ->
                ChatBubble(message = message)
            }

            items(
                items = pendingPreviews,
                key = { "preview_${it.id}" }
            ) { preview ->
                StatementConfirmationCard(
                    preview = preview,
                    onApply = { onApplyPreview(preview) },
                    onDismiss = { onDismissPreview(preview.id) }
                )
            }

            if (isBusy) {
                item(key = "chat_loading") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (sendState is ChatSendState.AnalyzingAttachment) {
                                "جاري تحليل الكشف/الرسالة البنكية..."
                            } else {
                                "جاري معالجة الطلب وتحديث الميزانية..."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Quick Suggestion Chips
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(QUICK_PROMPTS) { prompt ->
                SuggestionChip(
                    onClick = {
                        if (!isBusy) {
                            onSendMessage(prompt)
                        }
                    },
                    label = {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = AsserTheme.colors.elevatedCard,
                        labelColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
                )
            }
        }

        // Input Composer with Image/PDF Attachment Picker
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box {
                IconButton(
                    onClick = { showAttachMenu = true },
                    enabled = !isBusy,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("chat_attach_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AttachFile,
                        contentDescription = "إرفاق كشف بنكي أو صورة SMS",
                        tint = if (!isBusy) MaterialTheme.colorScheme.primary else AsserTheme.colors.subtleText
                    )
                }

                DropdownMenu(
                    expanded = showAttachMenu,
                    onDismissRequest = { showAttachMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("صورة / لقطة SMS بنكية") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Image,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            showAttachMenu = false
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("ملف PDF (كشف حساب)") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            showAttachMenu = false
                            pdfPicker.launch(arrayOf("application/pdf"))
                        }
                    )
                }
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        text = "اكتب أمرك أو أرفق كشف البنك الأهلي...",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                maxLines = 3,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = AsserTheme.colors.inputBackground,
                    unfocusedContainerColor = AsserTheme.colors.inputBackground,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = AsserTheme.colors.cardBorder
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_message_input")
            )

            IconButton(
                onClick = {
                    val toSend = inputText.trim()
                    if (toSend.isNotEmpty() && !isBusy) {
                        inputText = ""
                        onSendMessage(toSend)
                    }
                },
                enabled = inputText.isNotBlank() && !isBusy,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = AsserTheme.colors.inputBackground,
                    disabledContentColor = AsserTheme.colors.subtleText
                ),
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .testTag("chat_send_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "إرسال الرسالة",
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun StatementConfirmationCard(
    preview: ParsedStatementPreview,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    val targetMonthLabel = formatYearMonthArabic(preview.targetYearMonth) ?: preview.targetYearMonth
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("statement_preview_card"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.2.dp,
            if (preview.isApplied) AsserTheme.colors.surplus.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ReceiptLong,
                    contentDescription = null,
                    tint = if (preview.isApplied) AsserTheme.colors.surplus else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (preview.isApplied) "تم تطبيق الكشف البنكي" else "معاينة الكشف البنكي (NBE)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${preview.fileName} • دورة $targetMonthLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (preview.totalDueAmount != null || preview.postCutoffTotal != null) {
                HorizontalDivider(color = AsserTheme.colors.cardBorder.copy(alpha = 0.5f))
                preview.totalDueAmount?.let { due ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("المستحق للدورة القادمة (يوم 20):", style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = formatCurrency(due),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_NUMS),
                            fontWeight = FontWeight.Bold,
                            color = AsserTheme.colors.gold
                        )
                    }
                }
                preview.postCutoffTotal?.let { post ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("معاملات بعد يوم 20:", style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = formatCurrency(post),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_NUMS),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (preview.rlopInstallments.isNotEmpty()) {
                HorizontalDivider(color = AsserTheme.colors.cardBorder.copy(alpha = 0.5f))
                Text(
                    text = "أقساط RLOP المكتشفة (${preview.rlopInstallments.size}):",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                preview.rlopInstallments.forEach { inst ->
                    val progress = if (inst.currentInstallment != null && inst.totalInstallments != null) {
                        " (${inst.currentInstallment}/${inst.totalInstallments})"
                    } else ""
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "• ${inst.merchant}$progress",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatCurrency(inst.amount),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_NUMS),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (!preview.isApplied) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onApply,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("apply_statement_preview_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تطبيق على $targetMonthLabel", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("إلغاء")
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatEmptyState() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = "مساعد الميزانية الذكي",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "اكتب التعديل مباشرة أو اضغط أيقونة المشبك لإرفاق كشف حساب البنك الأهلي (PDF / صورة) لاستخراج أقساط RLOP وترحيلها للدورة القادمة.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ChatBubble(message: ChatMessageEntity) {
    val isUser = message.role == "user"
    val alignment = if (isUser) Alignment.Start else Alignment.End

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 310.dp),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 4.dp else 18.dp,
                bottomEnd = if (isUser) 18.dp else 4.dp
            ),
            color = when {
                message.isError -> AsserTheme.colors.deficitBackground
                isUser -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surface
            },
            border = BorderStroke(
                1.dp,
                when {
                    message.isError -> AsserTheme.colors.deficit.copy(alpha = 0.5f)
                    isUser -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    else -> AsserTheme.colors.cardBorder
                }
            )
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (message.isError) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = AsserTheme.colors.deficit,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "تنبيه",
                            style = MaterialTheme.typography.labelSmall,
                            color = AsserTheme.colors.deficit,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when {
                        message.isError -> AsserTheme.colors.deficit
                        isUser -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                )

                if (!message.actionsSummary.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AsserTheme.colors.surplusBackground
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = AsserTheme.colors.surplus,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = message.actionsSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = AsserTheme.colors.surplus,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun queryFileName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    } catch (_: Exception) {
        null
    }
}
