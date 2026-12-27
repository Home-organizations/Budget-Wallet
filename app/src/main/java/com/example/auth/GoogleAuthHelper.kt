package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.diagnostics.CrashReportManager
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.google.android.gms.common.api.ApiException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.example.AsserWalletApplication
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class GoogleAuthUiState(
    val isSigningIn: Boolean = false,
    val authError: GoogleSignInOutcome.Error? = null,
    val statusMessage: String? = null
)

/**
 * Runs Google Sign-In + FirebaseAuth credential exchange in applicationScope so
 * composition teardown (when FirebaseAuth.AuthStateListener exits AuthScreen)
 * never throws ForgottenCoroutineScopeException or cancels the exchange mid-flight.
 */
object GoogleAuthController {
    private val _state = MutableStateFlow(GoogleAuthUiState())
    val state: StateFlow<GoogleAuthUiState> = _state.asStateFlow()

    fun setStatusMessage(message: String?) {
        _state.update { it.copy(statusMessage = message, authError = null) }
    }

    fun clearFeedback() {
        _state.update { it.copy(authError = null, statusMessage = null) }
    }

    fun startGoogleSignIn(
        context: Context,
        credentialManager: CredentialManager,
        onSuccess: () -> Unit
    ) {
        if (_state.value.isSigningIn) return
        _state.value = GoogleAuthUiState(isSigningIn = true)
        AsserWalletApplication.applicationScope.launch {
            val outcome = try {
                signInWithGoogleCredentialManager(context, credentialManager)
            } catch (e: Throwable) {
                DiagnosticLogger.log(
                    DiagnosticCategory.AUTH,
                    "AuthController unexpected error: ${e.javaClass.simpleName}: ${e.message}"
                )
                CrashReportManager.recordHandledError("GoogleSignIn", e)
                GoogleSignInOutcome.Error(
                    title = "تعذر إكمال تسجيل الدخول",
                    message = "${e.javaClass.simpleName}: ${e.localizedMessage ?: "خطأ غير متوقع"}. يمكنك الدخول كضيف فوراً.",
                    code = e.javaClass.simpleName
                )
            }
            when (outcome) {
                is GoogleSignInOutcome.Success -> {
                    _state.value = GoogleAuthUiState(isSigningIn = false)
                    onSuccess()
                }
                is GoogleSignInOutcome.Cancelled -> {
                    _state.value = GoogleAuthUiState(
                        isSigningIn = false,
                        statusMessage = outcome.message
                    )
                }
                is GoogleSignInOutcome.Error -> {
                    _state.value = GoogleAuthUiState(
                        isSigningIn = false,
                        authError = outcome
                    )
                }
            }
        }
    }
}

sealed class GoogleSignInOutcome {
    data class Success(val email: String?, val displayName: String?) : GoogleSignInOutcome()
    data class Cancelled(val message: String) : GoogleSignInOutcome()
    data class Error(
        val title: String,
        val message: String,
        val code: String? = null,
        val sha1Hint: String? = null
    ) : GoogleSignInOutcome()
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

/**
 * Signs in with Google via Jetpack Credential Manager + Firebase Auth.
 * - Reads default_web_client_id dynamically (zero hardcoded OAuth client IDs).
 * - Maps Credential Manager & Google ApiException codes (10, 12500, 12501, 16) to actionable Arabic messages.
 * - Logs every stage to DiagnosticCategory.AUTH and records unexpected failures in CrashReportManager.
 */
suspend fun signInWithGoogleCredentialManager(
    context: Context,
    credentialManager: CredentialManager
): GoogleSignInOutcome {
    val identity = CrashReportManager.getApkIdentityInfo(context)
    val sha1 = identity.sha1Fingerprint

    DiagnosticLogger.log(
        DiagnosticCategory.AUTH,
        "GoogleSignIn started pkg=${identity.packageName} v${identity.versionName}(${identity.versionCode}) sha1=$sha1"
    )

    val fbDiag = diagnoseFirebaseState(context)
    if (!fbDiag.firebaseReady) {
        DiagnosticLogger.log(
            DiagnosticCategory.AUTH,
            "Aborted: FirebaseApp not initialized (hasGoogleAppId=${fbDiag.hasGoogleAppId}, hasDefaultWebClientId=${fbDiag.hasWebClientId}, firebaseAppsCount=${fbDiag.firebaseAppsCount}, reason=${fbDiag.reason})"
        )
        return GoogleSignInOutcome.Error(
            title = "Firebase غير مفعّل في هذه النسخة",
            message = "ملف google-services.json غير مهيأ داخل التطبيق. السبب: ${fbDiag.reason}. يمكنك المتابعة الآن عبر «الدخول كضيف (الوضع المحلي)» دون فقدان أي بيانات.",
            code = "FIREBASE_NOT_READY",
            sha1Hint = sha1
        )
    }

    val webClientId = resolveDefaultWebClientId(context)
    if (webClientId.isNullOrBlank()) {
        DiagnosticLogger.log(DiagnosticCategory.AUTH, "Aborted: default_web_client_id string missing")
        return GoogleSignInOutcome.Error(
            title = "إعداد OAuth غير مكتمل",
            message = "لم يُعثر على معرّف الويب (default_web_client_id) داخل موارد البناء. تأكد من وجود عميل Web OAuth في google-services.json وأضف بصمة SHA-1 التالية في Firebase Console ثم أعد تحميل الملف.",
            code = "MISSING_WEB_CLIENT_ID",
            sha1Hint = sha1
        )
    }

    val activity = context.findActivity()
    if (activity == null) {
        DiagnosticLogger.log(DiagnosticCategory.AUTH, "Aborted: Activity context not found")
        return GoogleSignInOutcome.Error(
            title = "تعذر فتح نافذة Google",
            message = "لم يتم العثور على شاشة نشطة (Activity) لعرض اختيار حساب Google.",
            code = "NO_ACTIVITY"
        )
    }

    DiagnosticLogger.log(DiagnosticCategory.AUTH, "Requesting CredentialManager with dynamic Web Client ID")

    return try {
        val googleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleOption)
            .build()

        val response = credentialManager.getCredential(
            context = activity,
            request = request
        )

        val credential = response.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
            DiagnosticLogger.log(DiagnosticCategory.AUTH, "Received Google ID token; exchanging with FirebaseAuth")

            val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
            val authResult = Firebase.auth.signInWithCredential(firebaseCredential).await()
            val user = authResult.user
            DiagnosticLogger.log(
                DiagnosticCategory.AUTH,
                "GoogleSignIn SUCCESS uid_suffix=${user?.uid?.takeLast(4).orEmpty()}"
            )
            GoogleSignInOutcome.Success(
                email = user?.email,
                displayName = user?.displayName
            )
        } else {
            DiagnosticLogger.log(DiagnosticCategory.AUTH, "Unexpected credential type: ${credential.type}")
            GoogleSignInOutcome.Error(
                title = "نوع بيانات اعتماد غير مدعوم",
                message = "عاد النظام ببيانات اعتماد غير متوقعة (${credential.type}). يمكنك الدخول كضيف الآن.",
                code = "UNSUPPORTED_CREDENTIAL"
            )
        }
    } catch (e: GetCredentialCancellationException) {
        DiagnosticLogger.log(DiagnosticCategory.AUTH, "GoogleSignIn cancelled by user")
        GoogleSignInOutcome.Cancelled("تم إلغاء تسجيل الدخول بحساب Google.")
    } catch (e: NoCredentialException) {
        DiagnosticLogger.log(
            DiagnosticCategory.AUTH,
            "NoCredentialException: ${e.message} (check Google account on device & SHA-1=$sha1)"
        )
        GoogleSignInOutcome.Error(
            title = "لا توجد حسابات Google متاحة أو البصمة غير مطابقة",
            message = "تأكد من إضافة حساب Google على الجهاز وأن بصمة SHA-1 الموقّع بها هذا التثبيت مضافة لـ ${identity.packageName} في Firebase Console. يمكنك المتابعة فوراً بوضع الضيف.",
            code = "NO_CREDENTIAL",
            sha1Hint = sha1
        )
    } catch (e: GoogleIdTokenParsingException) {
        DiagnosticLogger.log(DiagnosticCategory.AUTH, "GoogleIdTokenParsingException: ${e.message}")
        CrashReportManager.recordHandledError("GoogleSignIn", e)
        GoogleSignInOutcome.Error(
            title = "تعذر قراءة رمز Google",
            message = "فشل تحليل ID Token العائد من Google. جرّب مرة أخرى أو استخدم الدخول كضيف.",
            code = "TOKEN_PARSE_ERROR"
        )
    } catch (e: GetCredentialException) {
        val rawMsg = e.message.orEmpty()
        DiagnosticLogger.log(DiagnosticCategory.AUTH, "GetCredentialException type=${e.type} msg=$rawMsg")
        val apiCode = extractKnownGoogleErrorCode(e)
        mapGoogleAuthError(
            code = apiCode,
            rawType = e.type,
            rawMessage = rawMsg,
            packageName = identity.packageName,
            sha1 = sha1,
            throwable = e
        )
    } catch (e: ApiException) {
        DiagnosticLogger.log(DiagnosticCategory.AUTH, "ApiException statusCode=${e.statusCode} msg=${e.message}")
        mapGoogleAuthError(
            code = e.statusCode,
            rawType = "ApiException",
            rawMessage = e.message.orEmpty(),
            packageName = identity.packageName,
            sha1 = sha1,
            throwable = e
        )
    } catch (e: Throwable) {
        DiagnosticLogger.log(
            DiagnosticCategory.AUTH,
            "Unexpected error: ${e.javaClass.simpleName}: ${e.message}"
        )
        CrashReportManager.recordHandledError("GoogleSignIn", e)
        GoogleSignInOutcome.Error(
            title = "تعذر إكمال تسجيل الدخول",
            message = "${e.javaClass.simpleName}: ${e.localizedMessage ?: "خطأ غير متوقع"}. يمكنك الدخول كضيف فوراً.",
            code = e.javaClass.simpleName,
            sha1Hint = sha1
        )
    }
}

private fun extractKnownGoogleErrorCode(error: Throwable): Int? {
    var current: Throwable? = error
    while (current != null) {
        if (current is ApiException) return current.statusCode
        val msg = current.message.orEmpty()
        when {
            Regex("\\b12501\\b").containsMatchIn(msg) -> return 12501
            Regex("\\b12500\\b").containsMatchIn(msg) -> return 12500
            Regex("\\[10\\]|DEVELOPER_ERROR|code\\s*[:=]?\\s*10\\b", RegexOption.IGNORE_CASE).containsMatchIn(msg) -> return 10
            Regex("\\[16\\]|code\\s*[:=]?\\s*16\\b", RegexOption.IGNORE_CASE).containsMatchIn(msg) -> return 16
        }
        current = current.cause
    }
    return null
}

private fun mapGoogleAuthError(
    code: Int?,
    rawType: String,
    rawMessage: String,
    packageName: String,
    sha1: String,
    throwable: Throwable
): GoogleSignInOutcome {
    if (code == 12501) {
        return GoogleSignInOutcome.Cancelled("تم إلغاء تسجيل الدخول بحساب Google (12501).")
    }

    if (code != 16) {
        CrashReportManager.recordHandledError("GoogleSignIn", throwable)
    }

    return when (code) {
        10 -> GoogleSignInOutcome.Error(
            title = "خطأ تطابق التوقيع SHA-1 (DEVELOPER_ERROR • 10)",
            message = "بصمة SHA-1 الموقّع بها التطبيق على جهازك غير مسجّلة لـ $packageName في Firebase/Google Cloud Console.\nأضف البصمة الظاهرة بالأسفل في إعدادات المشروع ثم أعد تحديث google-services.json، أو تابع الآن بوضع الضيف.",
            code = "10 (DEVELOPER_ERROR)",
            sha1Hint = sha1
        )
        12500 -> GoogleSignInOutcome.Error(
            title = "فشل مصادقة Google (12500)",
            message = "تأكد من تفعيل Google Sign-In في Firebase Authentication ومن وجود خدمات Google Play محدثة وتطابق SHA-1.",
            code = "12500",
            sha1Hint = sha1
        )
        16 -> GoogleSignInOutcome.Error(
            title = "تم إغلاق نافذة التحقق أو حظر الحساب (16)",
            message = "جرّب الضغط مرة أخرى أو انتظر لحظات ثم أعد المحاولة. وضع الضيف متاح دائماً.",
            code = "16",
            sha1Hint = null
        )
        else -> GoogleSignInOutcome.Error(
            title = "فشل تسجيل الدخول بحساب Google",
            message = "${rawMessage.ifBlank { rawType }}\nيمكنك نسخ التفاصيل من لوحة الأعطال أو المتابعة كضيف.",
            code = code?.toString() ?: rawType,
            sha1Hint = sha1
        )
    }
}

fun signOutFromGoogle(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignedOut: () -> Unit = {}
) {
    scope.launch {
        DiagnosticLogger.log(DiagnosticCategory.AUTH, "Sign out started")
        if (isFirebaseReady(context)) {
            runCatching { Firebase.auth.signOut() }
                .onFailure { DiagnosticLogger.log(DiagnosticCategory.AUTH, "Firebase signOut error: ${it.message}") }
        }
        runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
            .onFailure { DiagnosticLogger.log(DiagnosticCategory.AUTH, "ClearCredentialState error: ${it.message}") }
        DiagnosticLogger.log(DiagnosticCategory.AUTH, "Sign out completed")
        onSignedOut()
    }
}
