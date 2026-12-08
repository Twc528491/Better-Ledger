package io.github.twc528491.betterledger.ui.security

import android.os.Build
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import io.github.twc528491.betterledger.R

/**
 * 本地安全锁（MVP.md 第 10 节 / ARCHITECTURE.md 第 9 节）：
 * 仅使用系统 BiometricPrompt（生物识别 / 设备凭据），不自行实现 PIN。
 * 默认关闭；开启后冷启动和较长时间（>30 秒）离开 App 后要求验证，验证前不显示账目（[LockedCover]）。
 */
class SecurityLock(
    private val activity: FragmentActivity,
    private val lock: AppLockViewModel,
) {

    /** 界面重建时系统验证界面仍在：重新接上回调。 */
    fun reattachIfPrompting() {
        if (lock.prompting) createPrompt()
    }

    fun promptIfLocked() {
        if (lock.state != AppLockState.LOCKED || lock.prompting) return
        if (BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS) != BiometricManager.BIOMETRIC_SUCCESS) {
            // 安全锁已启用时不能因验证方式临时不可用而绕过锁。
            activity.finishAffinity()
            return
        }
        lock.prompting = true
        createPrompt().authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(activity.getString(R.string.core_lock_title))
                .setSubtitle(activity.getString(R.string.core_lock_subtitle))
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build(),
        )
    }

    private fun createPrompt() = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                lock.prompting = false
                lock.onAuthenticated()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                lock.prompting = false
                // 任何取消或错误都关闭任务，避免返回键绕过系统验证。
                activity.finishAffinity()
            }
        },
    )

    /** 开启安全锁时，最近任务列表不显示账目缩略图。Android 13 以下只能用 FLAG_SECURE，会同时禁止截屏。 */
    fun hideFromRecents(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.setRecentsScreenshotEnabled(!hide)
        } else if (hide) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

private const val AUTHENTICATORS =
    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

/** 验证通过前代替应用内容显示。 */
@Composable
fun LockedCover() {
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.Lock,
            contentDescription = stringResource(R.string.core_lock_title),
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(48.dp),
        )
    }
}

/**
 * 开启安全锁前的一次性身份验证：验证成功后才写入启用标记，防止误触锁死。
 */
fun promptForEnrollment(
    activity: FragmentActivity,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit = {},
) {
    if (BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS) != BiometricManager.BIOMETRIC_SUCCESS
    ) {
        onDismiss()
        return
    }
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onDismiss()
            }
        },
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(activity.getString(R.string.core_lock_enable_title))
        .setSubtitle(activity.getString(R.string.core_lock_enable_subtitle))
        .setAllowedAuthenticators(AUTHENTICATORS)
        .build()
    prompt.authenticate(info)
}
