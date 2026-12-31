package com.tuanji.bookkeeping.ui.components

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.data.security.PinHash
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars
import com.tuanji.bookkeeping.ui.theme.TuanJiAlertDialog

fun canUseBiometricAuth(context: Context): Boolean {
    val manager = BiometricManager.from(context)
    val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
        BiometricManager.Authenticators.BIOMETRIC_WEAK
    return manager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
}

fun launchBiometricPrompt(
    activity: FragmentActivity,
    title: String = "解锁清欢账本",
    subtitle: String = "使用指纹或面容验证身份",
    onSuccess: () -> Unit,
    onError: (String) -> Unit
) {
    val executor = ContextCompat.getMainExecutor(activity)
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            super.onAuthenticationSucceeded(result)
            onSuccess()
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            super.onAuthenticationError(errorCode, errString)
            if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                errorCode != BiometricPrompt.ERROR_CANCELED
            ) {
                onError(errString.toString())
            }
        }
    }
    val prompt = BiometricPrompt(activity, executor, callback)
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setNegativeButtonText("使用 PIN 码")
        .setAllowedAuthenticators(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        )
        .build()
    prompt.authenticate(info)
}

@Composable
fun AppLockOverlay(
    biometricEnabled: Boolean,
    onVerifyPin: (String) -> Boolean,
    onBiometricUnlocked: () -> Unit,
    lockoutNotice: String? = null
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val biometricReady = remember(context, biometricEnabled) {
        biometricEnabled && activity != null && canUseBiometricAuth(context)
    }

    var pin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun triggerBiometric() {
        if (biometricReady && activity != null) {
            launchBiometricPrompt(
                activity = activity,
                onSuccess = onBiometricUnlocked,
                onError = { msg -> errorMsg = msg }
            )
        }
    }

    LaunchedEffect(biometricReady) {
        if (biometricReady) {
            triggerBiometric()
        }
    }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = SecureFlagPolicy.SecureOn
        )
    ) {
        SyncDialogSystemBars()
        AppLockContent(
            pin = pin,
            errorMsg = errorMsg,
            lockoutNotice = lockoutNotice,
            biometricReady = biometricReady,
            onDigit = { digit ->
                if (pin.length < 6) {
                    pin += digit
                    errorMsg = null
                }
            },
            onBackspace = {
                if (pin.isNotEmpty()) {
                    pin = pin.dropLast(1)
                    errorMsg = null
                }
            },
            onTriggerBiometric = ::triggerBiometric,
            onUnlock = {
                if (!PinHash.isValidPinFormat(pin)) {
                    errorMsg = "请输入 4-6 位数字 PIN"
                } else {
                    // 只在点“解锁”时校验一次，避免连续输错把失败次数算多
                    errorMsg = null
                    onVerifyPin(pin)
                    pin = ""
                }
            }
        )
    }
}

@Composable
internal fun AppLockContent(
    pin: String,
    errorMsg: String?,
    lockoutNotice: String?,
    biometricReady: Boolean,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onTriggerBiometric: () -> Unit,
    onUnlock: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    val buttonShape = RoundedCornerShape(design.buttonCorner)
    val fontScale = LocalDensity.current.fontScale

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) {
            val isLandscapeWide = maxWidth >= 520.dp && maxWidth > maxHeight
            val isCompactPortrait = !isLandscapeWide && (maxHeight < 600.dp || (maxHeight < 680.dp && fontScale >= 1.5f))
            val isShortScreen = maxHeight < 580.dp
            val keySize = when {
                maxHeight < 380.dp || isCompactPortrait -> 48.dp
                isLandscapeWide -> 50.dp
                else -> 64.dp
            }
            val keyGap = when {
                maxHeight < 380.dp || isCompactPortrait || isLandscapeWide -> 6.dp
                else -> 12.dp
            }
            val keyColGap = if (isLandscapeWide) 22.dp else 24.dp
            val keypadGridWidth = keySize * 3 + keyColGap * 2
            val avatarSize = when {
                isCompactPortrait && fontScale >= 1.5f -> 40.dp
                maxHeight < 420.dp || isCompactPortrait -> 46.dp
                else -> 72.dp
            }
            val lockBadgeSize = if (avatarSize <= 48.dp) 18.dp else 26.dp
            val showSubtitle = !(isCompactPortrait && fontScale >= 1.5f)
            val hintText = errorMsg ?: lockoutNotice ?: "输入 4–6 位数字后点击解锁"
            val isErrorHint = errorMsg != null || lockoutNotice != null

            val headerBlock: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = mod
                ) {
                    Box(contentAlignment = Alignment.BottomEnd) {
                        Image(
                            painter = painterResource(R.drawable.qinghuan_mascot),
                            contentDescription = "清欢账本",
                            modifier = Modifier
                                .size(avatarSize)
                                .clip(CircleShape)
                                .border(LocalTuanJiDesign.current.cardBorderWidth, MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(lockBadgeSize)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(if (lockBadgeSize <= 20.dp) 11.dp else 13.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(if (isCompactPortrait || isLandscapeWide) 6.dp else 14.dp))
                    Text(
                        "输入 PIN 码解锁",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        autoSize = TextAutoSize.StepBased(14.sp, 20.sp)
                    )
                    if (showSubtitle) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "本机账本已加密保护",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            autoSize = TextAutoSize.StepBased(10.sp, 12.sp)
                        )
                    }
                    Spacer(Modifier.height(if (isCompactPortrait || isLandscapeWide) 8.dp else 20.dp))

                    // 6-slot PIN indicator (supports 4~6 digit PINs)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (i in 0 until 6) {
                            val filled = i < pin.length
                            Box(
                                modifier = Modifier
                                    .size(if (isCompactPortrait) 12.dp else 14.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (filled) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                            )
                        }
                    }

                    Spacer(Modifier.height(if (isCompactPortrait || isLandscapeWide) 6.dp else 10.dp))
                    Text(
                        text = hintText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isErrorHint) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = if (isErrorHint) 2 else 1,
                        autoSize = if (isErrorHint) null else TextAutoSize.StepBased(10.sp, 12.sp)
                    )
                }
            }

            val keypadGrid: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(keyGap),
                    modifier = mod.width(keypadGridWidth)
                ) {
                    val rows = listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9")
                    )
                    rows.forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(keyColGap, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            row.forEach { digit ->
                                PinKeyButton(label = digit, keySize = keySize) { onDigit(digit) }
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(keyColGap, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (biometricReady) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .size(keySize)
                                    .clip(CircleShape)
                                    .clickable { onTriggerBiometric() }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.Fingerprint,
                                        contentDescription = "生物识别解锁",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        } else {
                            Spacer(Modifier.size(keySize))
                        }

                        PinKeyButton(label = "0", keySize = keySize) { onDigit("0") }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier
                                .size(keySize)
                                .clip(CircleShape)
                                .clickable { onBackspace() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Backspace,
                                    contentDescription = "退格",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            val actionButtons: @Composable (Modifier) -> Unit = { mod ->
                Row(
                    modifier = mod,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (biometricReady) {
                        OutlinedButton(
                            onClick = onTriggerBiometric,
                            shape = buttonShape,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("指纹/面容", maxLines = 1, softWrap = false)
                        }
                    }
                    Button(
                        onClick = onUnlock,
                        shape = buttonShape,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text("解锁", maxLines = 1, softWrap = false)
                    }
                }
            }

            if (isLandscapeWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(0.48f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center
                    ) {
                        headerBlock(Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    }
                    Column(
                        modifier = Modifier
                            .weight(0.52f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            keypadGrid(Modifier)
                        }
                        Spacer(Modifier.height(10.dp))
                        val actionWidth = if (biometricReady) 280.dp else keypadGridWidth
                        actionButtons(Modifier.widthIn(max = actionWidth).fillMaxWidth())
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = if (isCompactPortrait) 20.dp else 28.dp,
                            vertical = if (isCompactPortrait) 10.dp else 20.dp
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(
                            if (isCompactPortrait) 10.dp else if (isShortScreen) 14.dp else 22.dp,
                            Alignment.CenterVertically
                        )
                    ) {
                        headerBlock(Modifier.fillMaxWidth())
                        keypadGrid(Modifier)
                    }
                    Spacer(Modifier.height(if (isCompactPortrait) 8.dp else 14.dp))
                    val actionMaxWidth = if (biometricReady) 320.dp else keypadGridWidth.coerceAtLeast(240.dp)
                    actionButtons(Modifier.widthIn(max = actionMaxWidth).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun PinKeyButton(label: String, keySize: Dp, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier
            .size(keySize)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(14.sp, 24.sp)
            )
        }
    }
}

@Composable
fun SetupPinDialog(
    title: String,
    requireOldPin: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (oldPin: String, newPin: String) -> String?
) {
    val design = LocalTuanJiDesign.current
    var oldPin by remember { mutableStateOf("") }
    var pin1 by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    TuanJiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (requireOldPin) {
                    OutlinedTextField(
                        value = oldPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { oldPin = it; error = null } },
                        label = { Text("当前 PIN 码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = pin1,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { pin1 = it; error = null } },
                    label = { Text("新 PIN 码（4-6 位数字）") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pin2,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { pin2 = it; error = null } },
                    label = { Text("再次确认新 PIN 码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(design.buttonCorner),
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = {
                    when {
                        !PinHash.isValidPinFormat(pin1) -> error = "PIN 码需为 4 至 6 位数字"
                        pin1 != pin2 -> error = "两次输入的 PIN 码不一致"
                        else -> {
                            val err = onConfirm(oldPin, pin1)
                            if (err != null) error = err else onDismiss()
                        }
                    }
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = onDismiss
            ) { Text("取消") }
        }
    )
}
