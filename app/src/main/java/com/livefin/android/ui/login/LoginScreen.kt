package com.livefin.android.ui.login

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.livefin.android.R
import com.livefin.android.data.api.JellyfinUrlUtils
import com.livefin.android.data.model.PublicUser
import com.livefin.android.data.state.AppState
import com.livefin.android.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class LoginStep {
    SPLASH,
    SERVER,
    USER_SELECTION,
    PASSWORD,
    MANUAL,
    QUICK_CONNECT
}

/**
 * Multi-step LiveFin Login flow supporting both Mobile/Tablet and Android TV:
 * Splash -> Server Entry (with recent servers & "demo" trigger) -> Public User Carousel /
 * Quick Connect (3s polling) / Manual Login -> Password.
 */
@Composable
fun LoginScreen(
    appState: AppState,
    isTvMode: Boolean = false
) {
    val session by appState.uiState.collectAsState()
    val scope = rememberCoroutineScope()

    var step by remember { mutableStateOf(if (isTvMode) LoginStep.SERVER else LoginStep.SPLASH) }
    var serverInput by remember { mutableStateOf(appState.storage.getLastUsedServer()) }
    var normalizedServer by remember { mutableStateOf("") }
    var publicUsers by remember { mutableStateOf<List<PublicUser>>(emptyList()) }
    var selectedUser by remember { mutableStateOf<PublicUser?>(null) }
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    var isConnecting by remember { mutableStateOf(false) }

    var quickConnectCode by remember { mutableStateOf<String?>(null) }
    var quickConnectSecret by remember { mutableStateOf<String?>(null) }

    // Poll Quick Connect every 3 seconds while on QUICK_CONNECT step
    LaunchedEffect(step, quickConnectSecret) {
        val secret = quickConnectSecret
        if (step != LoginStep.QUICK_CONNECT || secret.isNullOrBlank()) return@LaunchedEffect
        while (step == LoginStep.QUICK_CONNECT) {
            delay(3_000L)
            val poll = appState.api.pollQuickConnect(normalizedServer, secret).getOrNull()
            if (poll?.authenticated == true) {
                val auth = appState.api.authenticateWithQuickConnect(normalizedServer, secret)
                auth.onSuccess { resp ->
                    appState.completeLogin(normalizedServer, resp.user.id, resp.user.name, resp.accessToken)
                }.onFailure { err ->
                    localError = err.message ?: "Quick Connect authentication failed."
                }
                break
            }
        }
    }

    fun connectToServer(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.equals("demo", ignoreCase = true)) {
            appState.activateDemoMode()
            return
        }
        val norm = JellyfinUrlUtils.normalizeServerUrl(trimmed)
        if (!JellyfinUrlUtils.isValidHttpUrl(norm)) {
            localError = "Please enter a valid Jellyfin server URL or IP address."
            return
        }
        isConnecting = true
        localError = null
        scope.launch {
            val usersResult = appState.api.getPublicUsers(norm)
            isConnecting = false
            normalizedServer = norm
            appState.addRecentServer(norm)
            usersResult.fold(
                onSuccess = { users ->
                    publicUsers = users
                    step = if (users.isNotEmpty()) LoginStep.USER_SELECTION else LoginStep.MANUAL
                },
                onFailure = {
                    // Check if server responds to System/Info/Public at all
                    val ping = appState.api.getSystemInfoPublic(norm)
                    if (ping.isSuccess) {
                        publicUsers = emptyList()
                        step = LoginStep.MANUAL
                    } else {
                        localError = "Could not connect to $norm. Check the address and network."
                    }
                }
            )
        }
    }

    fun startQuickConnect() {
        isConnecting = true
        localError = null
        scope.launch {
            val init = appState.api.initiateQuickConnect(normalizedServer)
            isConnecting = false
            init.fold(
                onSuccess = { qc ->
                    quickConnectCode = qc.code
                    quickConnectSecret = qc.secret
                    step = LoginStep.QUICK_CONNECT
                },
                onFailure = { err ->
                    localError = "Quick Connect unavailable: ${err.message}"
                }
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Background
        if (step == LoginStep.SPLASH && !isTvMode) {
            Image(
                painter = painterResource(R.drawable.splash_background),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.35f),
                                Color.Black.copy(alpha = 0.25f),
                                Color.Black.copy(alpha = 0.85f)
                            )
                        )
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            if (isTvMode) listOf(Color(0xFF004F7A), Color(0xFF081226), LiveFinBackground)
                            else listOf(Color(0xFF0F1B33), LiveFinBackground)
                        )
                    )
            )
        }

        when (step) {
            LoginStep.SPLASH -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 28.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Spacer(Modifier.height(16.dp))
                    Image(
                        painter = painterResource(R.drawable.livefin_logo_text_light),
                        contentDescription = "LiveFin",
                        modifier = Modifier.height(140.dp)
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Live TV & DVR for Jellyfin",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                        Text(
                            "Stream channels, browse your EPG, record shows, and watch up to 6 streams in MultiView.",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { step = LoginStep.SERVER },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                            contentPadding = PaddingValues(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(listOf(JellyfinPurple, JellyfinCyan)),
                                        RoundedCornerShape(16.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.LiveTv, null, tint = Color.White)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        "Login with Jellyfin",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                }
                            }
                        }
                        TextButton(onClick = { appState.activateDemoMode() }) {
                            Text("Try Demo Mode", color = LiveFinCyan, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            LoginStep.SERVER -> {
                LoginFormScaffold(
                    title = "Connect to Jellyfin",
                    subtitle = "Enter your Jellyfin server URL or type \"demo\" to preview LiveFin.",
                    showBack = !isTvMode,
                    onBack = { step = LoginStep.SPLASH },
                    error = localError ?: session.loginError
                ) {
                    OutlinedTextField(
                        value = serverInput,
                        onValueChange = { serverInput = it; localError = null },
                        label = { Text("Server Address") },
                        placeholder = { Text("192.168.1.50:8096 or https://tv.example.com") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(onGo = { connectToServer(serverInput) }),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { connectToServer(serverInput) },
                        enabled = !isConnecting && serverInput.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LiveFinBlue),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        if (isConnecting) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Continue", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (session.recentServers.isNotEmpty()) {
                        Spacer(Modifier.height(22.dp))
                        Text("Recent Servers", color = LiveFinCyan, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                        session.recentServers.forEach { recent ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable {
                                        serverInput = recent
                                        connectToServer(recent)
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Default.Dns, null, tint = LiveFinCyan, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text(recent, color = Color.White, modifier = Modifier.weight(1f), fontSize = 14.sp)
                                    IconButton(onClick = { appState.removeRecentServer(recent) }) {
                                        Icon(Icons.Default.DeleteOutline, "Remove", tint = Color.White.copy(alpha = 0.5f))
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    TextButton(
                        onClick = { appState.activateDemoMode() },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Explore Demo Mode", color = LiveFinCyan)
                    }
                }
            }

            LoginStep.USER_SELECTION -> {
                LoginFormScaffold(
                    title = "Select Account",
                    subtitle = normalizedServer,
                    showBack = true,
                    onBack = { step = LoginStep.SERVER; localError = null },
                    error = localError ?: session.loginError
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(publicUsers, key = { it.id }) { user ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                modifier = Modifier
                                    .width(128.dp)
                                    .clickable {
                                        selectedUser = user
                                        usernameInput = user.name
                                        passwordInput = ""
                                        if (!user.hasPassword) {
                                            scope.launch { appState.login(normalizedServer, user.name, "") }
                                        } else {
                                            step = LoginStep.PASSWORD
                                        }
                                    }
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(14.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(CircleShape)
                                            .background(LiveFinBlue.copy(alpha = 0.35f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!user.primaryImageTag.isNullOrBlank()) {
                                            AsyncImage(
                                                model = appState.api.userAvatarUrl(user.id, user.primaryImageTag, normalizedServer),
                                                imageLoader = appState.imageLoader,
                                                contentDescription = user.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(
                                                user.name.take(1).uppercase(),
                                                color = Color.White,
                                                fontSize = 24.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Text(user.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(22.dp))
                    Button(
                        onClick = { startQuickConnect() },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LiveFinBlue),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Icon(Icons.Default.QrCode2, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Quick Connect", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { step = LoginStep.MANUAL },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text("Manual Login", color = Color.White)
                    }
                }
            }

            LoginStep.PASSWORD -> {
                val user = selectedUser
                LoginFormScaffold(
                    title = "Welcome back, ${user?.name.orEmpty()}",
                    subtitle = normalizedServer,
                    showBack = true,
                    onBack = { step = LoginStep.USER_SELECTION; appState.clearLoginError() },
                    error = localError ?: session.loginError
                ) {
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            scope.launch { appState.login(normalizedServer, user?.name.orEmpty(), passwordInput) }
                        }),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            scope.launch { appState.login(normalizedServer, user?.name.orEmpty(), passwordInput) }
                        },
                        enabled = !session.isAuthenticating,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LiveFinBlue),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        if (session.isAuthenticating) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Sign In", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            LoginStep.MANUAL -> {
                LoginFormScaffold(
                    title = "Manual Sign In",
                    subtitle = normalizedServer,
                    showBack = true,
                    onBack = {
                        step = if (publicUsers.isNotEmpty()) LoginStep.USER_SELECTION else LoginStep.SERVER
                        appState.clearLoginError()
                    },
                    error = localError ?: session.loginError
                ) {
                    OutlinedTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            scope.launch { appState.login(normalizedServer, usernameInput.trim(), passwordInput) }
                        },
                        enabled = !session.isAuthenticating && usernameInput.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LiveFinBlue),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        if (session.isAuthenticating) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Sign In", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    TextButton(
                        onClick = { startQuickConnect() },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Use Quick Connect Instead", color = LiveFinCyan)
                    }
                }
            }

            LoginStep.QUICK_CONNECT -> {
                LoginFormScaffold(
                    title = "Quick Connect",
                    subtitle = "Open Jellyfin on another device -> Profile -> Quick Connect and enter this code:",
                    showBack = true,
                    onBack = {
                        quickConnectSecret = null
                        step = if (publicUsers.isNotEmpty()) LoginStep.USER_SELECTION else LoginStep.SERVER
                    },
                    error = localError ?: session.loginError
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.5.dp, LiveFinCyan),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = quickConnectCode ?: "------",
                            color = Color.White,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = if (isTvMode) 56.sp else 44.sp,
                            letterSpacing = 8.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 26.dp)
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CircularProgressIndicator(color = LiveFinCyan, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Waiting for authorization...", color = Color.White.copy(alpha = 0.78f))
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginFormScaffold(
    title: String,
    subtitle: String,
    showBack: Boolean,
    onBack: () -> Unit,
    error: String?,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (showBack) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Image(
                    painter = painterResource(R.drawable.livefin_wordmark_light),
                    contentDescription = "LiveFin",
                    modifier = Modifier.height(42.dp)
                )
                Spacer(Modifier.height(18.dp))
                Text(title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
                Spacer(Modifier.height(4.dp))
                Text(subtitle, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        color = LiveFinRed.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, LiveFinRed),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            error,
                            color = Color.White,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                content()
            }
        }
    }
}
