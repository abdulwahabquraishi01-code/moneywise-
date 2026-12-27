package com.moneywise.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val Navy = Color(0xFF17243A)
private val Green = Color(0xFF16865B)
private val Bg = Color(0xFFF4F7FB)
private val Red = Color(0xFFC64C3D)
private val Gray = Color(0xFF788391)
private val White = Color.White

private fun t(urdu: Boolean, ur: String, en: String): String {
    return if (urdu) ur else en
}

private fun money(value: Double): String {
    return String.format(Locale.US, "%,.2f", value)
}

private fun dateText(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    return SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(timestamp))
}

private fun numberValue(value: Any?): Double {
    return when (value) {
        is Number -> value.toDouble()
        else -> 0.0
    }
}

suspend fun <T> Task<T>.awaitCompat(): T =
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener {
            if (continuation.isActive) continuation.resume(it)
        }
        addOnFailureListener {
            if (continuation.isActive) continuation.resumeWithException(it)
        }
        addOnCanceledListener {
            continuation.cancel()
        }
    }

private fun errorMessage(error: Throwable?, urdu: Boolean): String {
    val raw = error?.localizedMessage.orEmpty()

    if (raw.contains("PERMISSION_DENIED", true) ||
        raw.contains("Missing or insufficient permissions", true)
    ) {
        return t(
            urdu,
            "Firebase کی اجازت نہیں ملی۔ Firestore Security Rules لگانے کے بعد دوبارہ کوشش کریں۔",
            "Firebase permission denied. Configure Firestore Security Rules and try again."
        )
    }

    if (raw.contains("network", true)) {
        return t(
            urdu,
            "انٹرنیٹ کنکشن چیک کریں۔",
            "Please check your internet connection."
        )
    }

    return raw.ifBlank {
        t(urdu, "عمل مکمل نہیں ہو سکا۔ دوبارہ کوشش کریں۔", "Operation failed. Please try again.")
    }
}

/* ---------------------------------------------------------
   MAIN ACTIVITY
--------------------------------------------------------- */

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            val firebase = FirebaseApp.initializeApp(this)

            if (firebase == null) {
                showStartupError(
                    "Firebase initialization failed.\n\n" +
                    "Check app/google-services.json and Firebase configuration."
                )
                return
            }

            val auth = FirebaseAuth.getInstance()

            setContent {
                MaterialTheme(
                    colorScheme = lightColorScheme(
                        primary = Green,
                        secondary = Navy,
                        background = Bg,
                        surface = White,
                        error = Red
                    )
                ) {
                    App(
                        auth = auth,
                        onGoogle = { googleSignIn(auth) },
                        onLink = { url -> openLink(url) }
                    )
                }
            }

        } catch (e: Exception) {
            showStartupError(
                "MoneyWise startup error:\n\n" +
                (e.localizedMessage ?: e.toString())
            )
        }
    }

    private fun showStartupError(message: String) {
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Green,
                    background = Bg
                )
            ) {
                StartupErrorScreen(message)
            }
        }
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
        }
    }

    private suspend fun googleSignIn(auth: FirebaseAuth): String {

        val clientId = getString(R.string.google_web_client_id)

        require(
            clientId.isNotBlank() &&
            !clientId.startsWith("YOUR_")
        ) {
            "Google Web Client ID is missing. Check strings.xml."
        }

        val nonce = MessageDigest.getInstance("SHA-256")
            .digest(UUID.randomUUID().toString().toByteArray())
            .joinToString("") { "%02x".format(it) }

        val googleOption = GetGoogleIdOption.Builder()
            .setServerClientId(clientId)
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .setNonce(nonce)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleOption)
            .build()

        val result = CredentialManager.create(this)
            .getCredential(this, request)

        val credential = result.credential

        if (
            credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            error("Google credential was not returned.")
        }

        val token = GoogleIdTokenCredential
            .createFrom(credential.data)
            .idToken

        auth.signInWithCredential(
            GoogleAuthProvider.getCredential(token, null)
        ).awaitCompat()

        saveProfile(auth)

        return "OK"
    }
}

/* ---------------------------------------------------------
   MONEYWISE SPLASH SCREEN
--------------------------------------------------------- */

@Composable
private fun SplashScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Navy)
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.file_000000005fa092a792d8b95866944cf9),
            contentDescription = "MoneyWise logo",
            modifier = Modifier.size(148.dp)
        )
        Spacer(Modifier.height(22.dp))
        Text(
            "MoneyWise",
            color = White,
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            "by Kinetix Digital PVT LTD",
            color = Color.LightGray,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(34.dp))
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(0.62f),
            color = Color(0xFF36C98B),
            trackColor = Color(0xFF40516A)
        )
        Spacer(Modifier.height(12.dp))
        Text("Loading...", color = Color.LightGray)
    }
}

/* ---------------------------------------------------------
   STARTUP ERROR SCREEN
--------------------------------------------------------- */

@Composable
private fun StartupErrorScreen(message: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .verticalScroll(rememberScrollState())
            .padding(22.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = Red,
            modifier = Modifier.size(54.dp)
        )

        Spacer(Modifier.height(16.dp))

        Text(
            "MoneyWise",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Navy
        )

        Text(
            "App could not start",
            style = MaterialTheme.typography.titleLarge,
            color = Red
        )

        Spacer(Modifier.height(12.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = White)
        ) {
            Text(
                message,
                modifier = Modifier.padding(16.dp),
                color = Navy
            )
        }

        Spacer(Modifier.height(12.dp))

        Text(
            "Check Firebase configuration, google-services.json and app dependencies.",
            color = Gray
        )
    }
}

/* ---------------------------------------------------------
   FIREBASE PROFILE
--------------------------------------------------------- */

private suspend fun saveProfile(auth: FirebaseAuth) {
    val user = auth.currentUser ?: return

    FirebaseFirestore.getInstance()
        .collection("users")
        .document(user.uid)
        .set(
            mapOf(
                "uid" to user.uid,
                "name" to (user.displayName ?: ""),
                "email" to (user.email ?: "").lowercase(Locale.ROOT),
                "emailVerified" to user.isEmailVerified,
                "updatedAt" to System.currentTimeMillis()
            ),
            SetOptions.merge()
        )
        .awaitCompat()
}

/* ---------------------------------------------------------
   DATA MODELS
--------------------------------------------------------- */

private data class Entry(
    val id: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val kind: String = "Expense",
    val category: String = "Other",
    val createdAt: Long = 0L
)

private data class WalletTx(
    val id: String = "",
    val type: String = "",
    val amount: Double = 0.0,
    val otherEmail: String = "",
    val status: String = "",
    val createdAt: Long = 0L
)

/* ---------------------------------------------------------
   ROOT APP
--------------------------------------------------------- */

@Composable
private fun App(
    auth: FirebaseAuth,
    onGoogle: suspend () -> String,
    onLink: (String) -> Unit
) {
    var urdu by rememberSaveable { mutableStateOf(true) }
    var user by remember { mutableStateOf(auth.currentUser) }
    var splashVisible by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        delay(1800)
        splashVisible = false
    }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener {
            user = it.currentUser
        }

        auth.addAuthStateListener(listener)

        onDispose {
            auth.removeAuthStateListener(listener)
        }
    }

    if (splashVisible) {
        SplashScreen()
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
    ) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(White)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.file_000000005fa092a792d8b95866944cf9),
                    contentDescription = "MoneyWise logo",
                    modifier = Modifier.size(38.dp)
                )

                Spacer(Modifier.width(9.dp))

                Text(
                    "MoneyWise",
                    fontWeight = FontWeight.Bold,
                    color = Navy,
                    style = MaterialTheme.typography.titleLarge
                )
            }

            OutlinedButton(onClick = { urdu = !urdu }) {
                Icon(Icons.Default.Language, contentDescription = null)
                Spacer(Modifier.width(5.dp))
                Text(if (urdu) "English" else "اردو")
            }
        }

        Box(Modifier.weight(1f)) {
            when {
                user == null -> {
                    AuthScreen(auth, onGoogle, urdu)
                }

                user?.isEmailVerified == false &&
                    user?.providerData?.none { it.providerId == "google.com" } == true -> {
                    VerifyScreen(auth, urdu)
                }

                else -> {
                    HomeScreen(auth, onLink, urdu)
                }
            }
        }
    }
}

/* ---------------------------------------------------------
   LOGIN / REGISTER
--------------------------------------------------------- */

@Composable
private fun AuthScreen(
    auth: FirebaseAuth,
    onGoogle: suspend () -> String,
    urdu: Boolean
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var register by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.Center
    ) {

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = White)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp)
            ) {

                Image(
                    painter = painterResource(id = R.drawable.file_000000005fa092a792d8b95866944cf9),
                    contentDescription = "MoneyWise logo",
                    modifier = Modifier.size(72.dp)
                )

                Text(
                    "MoneyWise",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Navy
                )

                Text("by Kinetix Digital PVT LTD", color = Gray)

                Text(
                    t(
                        urdu,
                        if (register) "نیا اکاؤنٹ بنائیں" else "اپنے اکاؤنٹ میں داخل ہوں",
                        if (register) "Create a new account" else "Sign in to your account"
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it.trim() },
                    label = { Text(t(urdu, "ای میل ایڈریس", "Email Address")) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email
                    )
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = {
                        Text(t(urdu, "پاس ورڈ، کم از کم چھ حروف", "Password, at least 6 characters"))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !busy,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    )
                )

                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = ""

                            try {
                                if (register) {
                                    auth.createUserWithEmailAndPassword(
                                        email,
                                        password
                                    ).awaitCompat()

                                    auth.currentUser
                                        ?.sendEmailVerification()
                                        ?.awaitCompat()

                                    auth.signOut()

                                    message = t(
                                        urdu,
                                        "اکاؤنٹ بن گیا ہے۔ پہلے اپنی ای میل کی تصدیق کریں۔",
                                        "Account created. Please verify your email first."
                                    )

                                } else {
                                    auth.signInWithEmailAndPassword(
                                        email,
                                        password
                                    ).awaitCompat()

                                    val current = auth.currentUser

                                    if (
                                        current?.isEmailVerified != true &&
                                        current?.providerData?.none {
                                            it.providerId == "google.com"
                                        } == true
                                    ) {
                                        current.sendEmailVerification().awaitCompat()
                                        auth.signOut()

                                        message = t(
                                            urdu,
                                            "براہ کرم پہلے اپنی ای میل کی تصدیق کریں۔",
                                            "Please verify your email first."
                                        )
                                    } else {
                                        saveProfile(auth)
                                    }
                                }

                            } catch (e: Exception) {
                                message = errorMessage(e, urdu)
                            }

                            busy = false
                        }
                    },
                    enabled = !busy &&
                        email.contains("@") &&
                        password.length >= 6,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        t(
                            urdu,
                            if (register) "اکاؤنٹ بنائیں" else "داخل ہوں",
                            if (register) "Create Account" else "Login"
                        )
                    )
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = ""

                            try {
                                onGoogle()
                                message = ""
                            } catch (e: Exception) {
                                message = errorMessage(e, urdu)
                            }

                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.google_g),
                        contentDescription = "Google",
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        t(
                            urdu,
                            "گوگل کے ذریعے جاری رکھیں",
                            "Continue with Google"
                        )
                    )
                }

                TextButton(
                    onClick = {
                        register = !register
                        message = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        t(
                            urdu,
                            if (register) "پہلے سے اکاؤنٹ ہے؟ داخل ہوں" else "نیا اکاؤنٹ بنائیں",
                            if (register) "Already have an account? Login" else "Create a new account"
                        )
                    )
                }

                TextButton(
                    onClick = {
                        if (email.contains("@")) {
                            auth.sendPasswordResetEmail(email)
                                .addOnCompleteListener {
                                    message = if (it.isSuccessful) {
                                        t(
                                            urdu,
                                            "پاس ورڈ تبدیل کرنے کی ای میل بھیج دی گئی ہے۔",
                                            "Password reset email sent."
                                        )
                                    } else {
                                        errorMessage(it.exception, urdu)
                                    }
                                }
                        } else {
                            message = t(
                                urdu,
                                "پہلے درست ای میل لکھیں۔",
                                "Enter a valid email first."
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy
                ) {
                    Text(t(urdu, "پاس ورڈ بھول گئے؟", "Forgot Password?"))
                }

                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }

                if (message.isNotBlank()) {
                    Text(message, color = Red)
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Text(
            "MoneyWise by Kinetix Digital PVT LTD",
            modifier = Modifier.fillMaxWidth(),
            color = Gray,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

/* ---------------------------------------------------------
   EMAIL VERIFICATION
--------------------------------------------------------- */

@Composable
private fun VerifyScreen(
    auth: FirebaseAuth,
    urdu: Boolean
) {
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {

        Icon(
            Icons.Default.MarkEmailRead,
            contentDescription = null,
            tint = Green,
            modifier = Modifier.size(62.dp)
        )

        Spacer(Modifier.height(14.dp))

        Text(
            t(urdu, "ای میل کی تصدیق", "Email Verification"),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        Text(auth.currentUser?.email.orEmpty(), color = Gray)

        Spacer(Modifier.height(10.dp))

        Text(
            message.ifBlank {
                t(
                    urdu,
                    "جاری رکھنے کے لیے اپنی ای میل کی تصدیق کریں۔",
                    "Verify your email to continue."
                )
            }
        )

        Spacer(Modifier.height(16.dp))

        Button(
            onClick = {
                scope.launch {
                    busy = true

                    try {
                        auth.currentUser
                            ?.sendEmailVerification()
                            ?.awaitCompat()

                        message = t(
                            urdu,
                            "تصدیق کی ای میل دوبارہ بھیج دی گئی ہے۔",
                            "Verification email sent again."
                        )
                    } catch (e: Exception) {
                        message = errorMessage(e, urdu)
                    }

                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(t(urdu, "تصدیق کی ای میل دوبارہ بھیجیں", "Resend Verification Email"))
        }

        OutlinedButton(
            onClick = {
                scope.launch {
                    busy = true

                    try {
                        auth.currentUser?.reload()?.awaitCompat()

                        if (auth.currentUser?.isEmailVerified == true) {
                            saveProfile(auth)
                            message = t(
                                urdu,
                                "ای میل کی تصدیق ہو گئی ہے۔",
                                "Email verified successfully."
                            )
                        } else {
                            message = t(
                                urdu,
                                "ابھی تصدیق نہیں ہوئی۔ ای میل کھول کر تصدیق کریں۔",
                                "Not verified yet. Open your email and verify first."
                            )
                        }
                    } catch (e: Exception) {
                        message = errorMessage(e, urdu)
                    }

                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(t(urdu, "تصدیق دوبارہ چیک کریں", "Check Verification"))
        }

        OutlinedButton(
            onClick = { auth.signOut() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(t(urdu, "واپس جائیں", "Back to Login"))
        }

        if (busy) {
            CircularProgressIndicator(color = Green)
        }
    }
}

/* ---------------------------------------------------------
   HOME SCREEN
--------------------------------------------------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    auth: FirebaseAuth,
    onLink: (String) -> Unit,
    urdu: Boolean
) {
    val user = auth.currentUser ?: return
    val db = remember { FirebaseFirestore.getInstance() }
    val scope = rememberCoroutineScope()

    var page by rememberSaveable { mutableStateOf("Overview") }
    var entries by remember { mutableStateOf(emptyList<Entry>()) }
    var txs by remember { mutableStateOf(emptyList<WalletTx>()) }
    var walletBalance by remember { mutableStateOf(0.0) }
    var budget by remember { mutableStateOf(0.0) }
    var goal by remember { mutableStateOf(0.0) }
    var showAdd by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    DisposableEffect(user.uid) {

        val entriesListener = db
            .collection("users")
            .document(user.uid)
            .collection("entries")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->

                if (error != null) {
                    message = errorMessage(error, urdu)
                } else {
                    entries = snapshot?.documents?.map { doc ->
                        Entry(
                            id = doc.id,
                            title = doc.getString("title") ?: "",
                            amount = numberValue(doc.get("amount")),
                            kind = doc.getString("kind") ?: "Expense",
                            category = doc.getString("category") ?: "Other",
                            createdAt = doc.getLong("createdAt") ?: 0L
                        )
                    } ?: emptyList()
                }
            }

        val userListener = db
            .collection("users")
            .document(user.uid)
            .addSnapshotListener { snapshot, error ->

                if (error != null) {
                    message = errorMessage(error, urdu)
                } else {
                    walletBalance = numberValue(snapshot?.get("balance"))
                    budget = numberValue(snapshot?.get("monthlyBudget"))
                    goal = numberValue(snapshot?.get("savingsGoal"))
                }
            }

        val walletListener = db
            .collection("users")
            .document(user.uid)
            .collection("walletTransactions")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->

                if (error != null) {
                    message = errorMessage(error, urdu)
                } else {
                    txs = snapshot?.documents?.map { doc ->
                        WalletTx(
                            id = doc.id,
                            type = doc.getString("type") ?: "",
                            amount = numberValue(doc.get("amount")),
                            otherEmail = doc.getString("otherEmail") ?: "",
                            status = doc.getString("status") ?: "",
                            createdAt = doc.getLong("createdAt") ?: 0L
                        )
                    } ?: emptyList()
                }
            }

        onDispose {
            entriesListener.remove()
            userListener.remove()
            walletListener.remove()
        }
    }

    val income = entries
        .filter { it.kind == "Income" }
        .sumOf { it.amount }

    val expense = entries
        .filter { it.kind == "Expense" }
        .sumOf { it.amount }

    val monthStart = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val monthExpense = entries
        .filter {
            it.kind == "Expense" && it.createdAt >= monthStart
        }
        .sumOf { it.amount }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "MoneyWise",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            t(urdu, "ذاتی مالی ریکارڈ", "Personal Finance Record"),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { auth.signOut() }) {
                        Icon(Icons.Default.Logout, contentDescription = "Logout")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                val tabs = listOf(
                    "Overview" to Icons.Default.Home,
                    "Transactions" to Icons.Default.ReceiptLong,
                    "Reports" to Icons.Default.BarChart,
                    "Wallet" to Icons.Default.AccountBalanceWallet,
                    "Company" to Icons.Default.Business
                )

                tabs.forEach { (name, icon) ->
                    NavigationBarItem(
                        selected = page == name,
                        onClick = { page = name },
                        icon = { Icon(icon, contentDescription = null) },
                        label = {
                            Text(
                                when (name) {
                                    "Overview" -> t(urdu, "خلاصہ", "Overview")
                                    "Transactions" -> t(urdu, "ریکارڈ", "Transactions")
                                    "Reports" -> t(urdu, "رپورٹس", "Reports")
                                    "Wallet" -> t(urdu, "والٹ", "Wallet")
                                    else -> t(urdu, "کمپنی", "Company")
                                }
                            )
                        }
                    )
                }
            }
        },
        floatingActionButton = {
            if (page == "Overview" || page == "Transactions") {
                FloatingActionButton(
                    onClick = { showAdd = true },
                    containerColor = Green
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "Add",
                        tint = White
                    )
                }
            }
        }
    ) { padding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {

            if (message.isNotBlank()) {
                Text(message, color = Red)
                Spacer(Modifier.height(8.dp))
            }

            when (page) {

                "Wallet" -> {
                    WalletPage(
                        auth,
                        db,
                        walletBalance,
                        txs,
                        urdu
                    )
                }

                "Transactions" -> {
                    TransactionsPage(entries, urdu) { entry ->
                        scope.launch {
                            try {
                                db.collection("users")
                                    .document(user.uid)
                                    .collection("entries")
                                    .document(entry.id)
                                    .delete()
                                    .awaitCompat()

                                message = t(
                                    urdu,
                                    "ریکارڈ حذف ہو گیا ہے۔",
                                    "Transaction deleted."
                                )
                            } catch (e: Exception) {
                                message = errorMessage(e, urdu)
                            }
                        }
                    }
                }

                "Reports" -> {
                    ReportsPage(
                        income,
                        expense,
                        monthExpense,
                        budget,
                        goal,
                        entries,
                        urdu
                    ) { newBudget, newGoal ->

                        scope.launch {
                            try {
                                db.collection("users")
                                    .document(user.uid)
                                    .set(
                                        mapOf(
                                            "monthlyBudget" to newBudget,
                                            "savingsGoal" to newGoal
                                        ),
                                        SetOptions.merge()
                                    )
                                    .awaitCompat()

                                message = t(
                                    urdu,
                                    "محفوظ ہو گیا ہے۔",
                                    "Saved successfully."
                                )
                            } catch (e: Exception) {
                                message = errorMessage(e, urdu)
                            }
                        }
                    }
                }

                "Company" -> {
                    CompanyPage(
                        user.email ?: "",
                        onLink,
                        urdu
                    )
                }

                else -> {
                    OverviewPage(
                        user.displayName ?: user.email ?: "",
                        walletBalance,
                        income,
                        expense,
                        monthExpense,
                        budget,
                        entries,
                        urdu
                    ) {
                        page = "Wallet"
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddDialog(
            urdu,
            onDismiss = { showAdd = false }
        ) { title, amount, kind, category ->

            scope.launch {
                try {
                    db.collection("users")
                        .document(user.uid)
                        .collection("entries")
                        .add(
                            mapOf(
                                "title" to title,
                                "amount" to amount,
                                "kind" to kind,
                                "category" to category,
                                "createdAt" to System.currentTimeMillis()
                            )
                        )
                        .awaitCompat()

                    showAdd = false

                    message = t(
                        urdu,
                        "ریکارڈ محفوظ ہو گیا ہے۔",
                        "Record saved successfully."
                    )
                } catch (e: Exception) {
                    message = errorMessage(e, urdu)
                }
            }
        }
    }
}

/* ---------------------------------------------------------
   OVERVIEW
--------------------------------------------------------- */

@Composable
private fun OverviewPage(
    name: String,
    wallet: Double,
    income: Double,
    expense: Double,
    monthExpense: Double,
    budget: Double,
    entries: List<Entry>,
    urdu: Boolean,
    openWallet: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        Text(
            t(urdu, "السلام علیکم، $name", "Hello, $name"),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Navy
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Navy)
        ) {
            Column(Modifier.padding(20.dp)) {

                Text(
                    t(urdu, "والٹ کا بیلنس", "Wallet Balance"),
                    color = Color.LightGray
                )

                Text(
                    "Rs " + money(wallet),
                    color = White,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(10.dp))

                Button(
                    onClick = openWallet,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Green
                    )
                ) {
                    Text(t(urdu, "والٹ کھولیں", "Open Wallet"))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.weight(1f)) {
                InfoCard(
                    t(urdu, "کل آمدن", "Total Income"),
                    "Rs " + money(income),
                    Green
                )
            }

            Box(Modifier.weight(1f)) {
                InfoCard(
                    t(urdu, "کل خرچ", "Total Expense"),
                    "Rs " + money(expense),
                    Red
                )
            }
        }

        InfoCard(
            t(urdu, "ریکارڈ کا بیلنس", "Record Balance"),
            "Rs " + money(income - expense),
            Navy
        )

        InfoCard(
            t(urdu, "اس مہینے کا خرچ", "This Month Expense"),
            "Rs " + money(monthExpense),
            Navy
        )

        if (budget > 0) {
            InfoCard(
                t(urdu, "ماہانہ بجٹ", "Monthly Budget"),
                "Rs " + money(budget) +
                    " • " +
                    t(urdu, "باقی", "Remaining") +
                    " Rs " + money(budget - monthExpense),
                if (budget >= monthExpense) Green else Red
            )

            LinearProgressIndicator(
                progress = {
                    (monthExpense / budget)
                        .toFloat()
                        .coerceIn(0f, 1f)
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Text(
            t(urdu, "تازہ ریکارڈ", "Recent Transactions"),
            fontWeight = FontWeight.Bold,
            color = Navy
        )

        if (entries.isEmpty()) {
            Text(
                t(urdu, "ابھی کوئی ریکارڈ نہیں ہے۔", "No transactions yet."),
                color = Gray
            )
        }

        entries.take(5).forEach {
            EntryCard(it, urdu, null)
        }

        Spacer(Modifier.height(70.dp))
    }
}

/* ---------------------------------------------------------
   TRANSACTIONS
--------------------------------------------------------- */

@Composable
private fun TransactionsPage(
    entries: List<Entry>,
    urdu: Boolean,
    onDelete: (Entry) -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }

    val shown = entries.filter {
        (filter == "All" || it.kind == filter) &&
            (
                search.isBlank() ||
                    it.title.contains(search, true) ||
                    it.category.contains(search, true)
                )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text(t(urdu, "تلاش کریں", "Search")) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null)
            }
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {

            listOf(
                "All" to t(urdu, "سب", "All"),
                "Income" to t(urdu, "آمدن", "Income"),
                "Expense" to t(urdu, "خرچ", "Expense")
            ).forEach { (key, label) ->

                FilterChip(
                    selected = filter == key,
                    onClick = { filter = key },
                    label = { Text(label) }
                )
            }
        }

        if (shown.isEmpty()) {
            Text(
                t(urdu, "کوئی ریکارڈ نہیں ملا۔", "No transactions found."),
                color = Gray
            )
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(shown, key = { it.id }) { entry ->
                EntryCard(entry, urdu) {
                    onDelete(entry)
                }
            }

            item {
                Spacer(Modifier.height(70.dp))
            }
        }
    }
}

/* ---------------------------------------------------------
   ENTRY CARD
--------------------------------------------------------- */

@Composable
private fun EntryCard(
    entry: Entry,
    urdu: Boolean,
    onDelete: (() -> Unit)?
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = White)
    ) {
        Row(
            modifier = Modifier
                .padding(14.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Column(Modifier.weight(1f)) {

                Text(
                    entry.title,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    entry.category + " • " + dateText(entry.createdAt),
                    color = Gray
                )

                Text(
                    if (entry.kind == "Income") {
                        t(urdu, "آمدن", "Income")
                    } else {
                        t(urdu, "خرچ", "Expense")
                    },
                    color = Gray
                )
            }

            Text(
                (if (entry.kind == "Income") "+ " else "- ") +
                    "Rs " + money(entry.amount),
                color = if (entry.kind == "Income") Green else Red,
                fontWeight = FontWeight.Bold
            )

            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete",
                        tint = Red
                    )
                }
            }
        }
    }
}

/* ---------------------------------------------------------
   REPORTS
--------------------------------------------------------- */

@Composable
private fun ReportsPage(
    income: Double,
    expense: Double,
    monthExpense: Double,
    budget: Double,
    goal: Double,
    entries: List<Entry>,
    urdu: Boolean,
    onSave: (Double, Double) -> Unit
) {
    var budgetText by remember(budget) {
        mutableStateOf(if (budget > 0) budget.toString() else "")
    }

    var goalText by remember(goal) {
        mutableStateOf(if (goal > 0) goal.toString() else "")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        InfoCard(
            t(urdu, "کل آمدن", "Total Income"),
            "Rs " + money(income),
            Green
        )

        InfoCard(
            t(urdu, "کل خرچ", "Total Expense"),
            "Rs " + money(expense),
            Red
        )

        InfoCard(
            t(urdu, "بچت", "Savings"),
            "Rs " + money(income - expense),
            Navy
        )

        InfoCard(
            t(urdu, "اس مہینے کا خرچ", "This Month Expense"),
            "Rs " + money(monthExpense),
            Navy
        )

        Text(
            t(urdu, "زمرے کے حساب سے خرچ", "Expense by Category"),
            fontWeight = FontWeight.Bold,
            color = Navy
        )

        entries
            .filter { it.kind == "Expense" }
            .groupBy { it.category }
            .forEach { (category, list) ->
                InfoCard(
                    category,
                    "Rs " + money(list.sumOf { it.amount }),
                    Navy
                )
            }

        OutlinedTextField(
            value = budgetText,
            onValueChange = {
                budgetText = it.filter { c ->
                    c.isDigit() || c == '.'
                }
            },
            label = {
                Text(t(urdu, "ماہانہ بجٹ", "Monthly Budget"))
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal
            )
        )

        OutlinedTextField(
            value = goalText,
            onValueChange = {
                goalText = it.filter { c ->
                    c.isDigit() || c == '.'
                }
            },
            label = {
                Text(t(urdu, "بچت کا ہدف", "Savings Goal"))
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal
            )
        )

        Button(
            onClick = {
                val b = budgetText.toDoubleOrNull() ?: 0.0
                val g = goalText.toDoubleOrNull() ?: 0.0

                if (b >= 0 && g >= 0) {
                    onSave(b, g)
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(t(urdu, "محفوظ کریں", "Save"))
        }

        Spacer(Modifier.height(30.dp))
    }
}

/* ---------------------------------------------------------
   COMPANY PAGE
--------------------------------------------------------- */

@Composable
private fun CompanyPage(
    email: String,
    onLink: (String) -> Unit,
    urdu: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Navy)
        ) {
            Column(Modifier.padding(20.dp)) {

                Icon(
                    Icons.Default.Business,
                    contentDescription = null,
                    tint = White,
                    modifier = Modifier.size(38.dp)
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    "MoneyWise",
                    color = White,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "by Kinetix Digital PVT LTD",
                    color = Color.LightGray
                )
            }
        }

        InfoCard(
            t(urdu, "آپ کی ای میل", "Your Email"),
            email,
            Navy
        )

        InfoCard(
            t(urdu, "ایپ", "Application"),
            "MoneyWise",
            Green
        )

        InfoCard(
            t(urdu, "ڈویلپر", "Developer"),
            "Kinetix Digital PVT LTD",
            Navy
        )

        Text(
            t(
                urdu,
                "یہ ایپ آپ کی آمدن، اخراجات، بجٹ، بچت اور والٹ ریکارڈ کو منظم کرنے کے لیے بنائی گئی ہے۔",
                "This application helps you organize income, expenses, budgets, savings and wallet records."
            ),
            color = Gray
        )

        OutlinedButton(
            onClick = {
                onLink("https://github.com/abdulwahabquraishi01-code")
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Code, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(t(urdu, "ڈویلپر پروفائل", "Developer Profile"))
        }

        Spacer(Modifier.height(25.dp))
    }
}

/* ---------------------------------------------------------
   WALLET
--------------------------------------------------------- */

@Composable
private fun WalletPage(
    auth: FirebaseAuth,
    db: FirebaseFirestore,
    balance: Double,
    txs: List<WalletTx>,
    urdu: Boolean
) {
    val user = auth.currentUser ?: return
    val scope = rememberCoroutineScope()

    var receiver by rememberSaveable { mutableStateOf("") }
    var sendAmount by rememberSaveable { mutableStateOf("") }
    var addAmount by rememberSaveable { mutableStateOf("") }
    var withdrawAmount by rememberSaveable { mutableStateOf("") }

    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Navy)
            ) {
                Column(Modifier.padding(20.dp)) {

                    Text(
                        t(urdu, "والٹ کا بیلنس", "Wallet Balance"),
                        color = Color.LightGray
                    )

                    Text(
                        "Rs " + money(balance),
                        color = White,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = White)
            ) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {

                    Text(
                        t(urdu, "دوسرے صارف کو رقم بھیجیں", "Send Money to User"),
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextField(
                        value = receiver,
                        onValueChange = { receiver = it.trim() },
                        label = {
                            Text(t(urdu, "دوسرے صارف کی ای میل", "Receiver Email"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email
                        )
                    )

                    OutlinedTextField(
                        value = sendAmount,
                        onValueChange = {
                            sendAmount = it.filter { c ->
                                c.isDigit() || c == '.'
                            }
                        },
                        label = {
                            Text(t(urdu, "رقم", "Amount"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal
                        )
                    )

                    Button(
                        onClick = {
                            scope.launch {
                                busy = true
                                message = ""

                                try {
                                    val amount = sendAmount.toDoubleOrNull()
                                        ?: error(
                                            t(urdu, "درست رقم لکھیں۔", "Enter a valid amount.")
                                        )

                                    require(amount > 0) {
                                        t(urdu, "رقم صفر سے زیادہ ہونی چاہیے۔", "Amount must be greater than zero.")
                                    }

                                    require(receiver.contains("@")) {
                                        t(urdu, "درست ای میل لکھیں۔", "Enter a valid email.")
                                    }

                                    require(
                                        receiver.lowercase(Locale.ROOT) !=
                                            (user.email ?: "").lowercase(Locale.ROOT)
                                    ) {
                                        t(urdu, "آپ خود کو رقم نہیں بھیج سکتے۔", "You cannot send money to yourself.")
                                    }

                                    val found = db.collection("users")
                                        .whereEqualTo(
                                            "email",
                                            receiver.lowercase(Locale.ROOT)
                                        )
                                        .limit(1)
                                        .get()
                                        .awaitCompat()

                                    val other = found.documents.firstOrNull()
                                        ?: error(
                                            t(urdu, "اس ای میل کا کوئی صارف نہیں ملا۔", "No user found with this email.")
                                        )

                                    val now = System.currentTimeMillis()
                                    val transactionId = UUID.randomUUID().toString()

                                    db.runTransaction { transaction ->

                                        val myRef = db.collection("users")
                                            .document(user.uid)

                                        val otherRef = db.collection("users")
                                            .document(other.id)

                                        val myBalance = numberValue(
                                            transaction.get(myRef).get("balance")
                                        )

                                        val otherBalance = numberValue(
                                            transaction.get(otherRef).get("balance")
                                        )

                                        if (myBalance < amount) {
                                            error(
                                                t(urdu, "والٹ بیلنس ناکافی ہے۔", "Insufficient wallet balance.")
                                            )
                                        }

                                        transaction.update(
                                            myRef,
                                            "balance",
                                            myBalance - amount
                                        )

                                        transaction.update(
                                            otherRef,
                                            "balance",
                                            otherBalance + amount
                                        )

                                        transaction.set(
                                            myRef.collection("walletTransactions")
                                                .document(transactionId),
                                            mapOf(
                                                "type" to "Sent",
                                                "amount" to amount,
                                                "otherEmail" to receiver.lowercase(Locale.ROOT),
                                                "status" to "completed",
                                                "createdAt" to now
                                            )
                                        )

                                        transaction.set(
                                            otherRef.collection("walletTransactions")
                                                .document(transactionId),
                                            mapOf(
                                                "type" to "Received",
                                                "amount" to amount,
                                                "otherEmail" to (user.email ?: ""),
                                                "status" to "completed",
                                                "createdAt" to now
                                            )
                                        )

                                        null
                                    }.awaitCompat()

                                    message = t(
                                        urdu,
                                        "رقم بھیج دی گئی ہے۔",
                                        "Money sent successfully."
                                    )

                                    sendAmount = ""

                                } catch (e: Exception) {
                                    message = errorMessage(e, urdu)
                                }

                                busy = false
                            }
                        },
                        enabled = !busy &&
                            receiver.contains("@") &&
                            sendAmount.toDoubleOrNull()?.let { it > 0 } == true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(t(urdu, "رقم بھیجیں", "Send Money"))
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = White)
            ) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {

                    Text(
                        t(urdu, "رقم شامل کریں", "Add Cash"),
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextField(
                        value = addAmount,
                        onValueChange = {
                            addAmount = it.filter { c ->
                                c.isDigit() || c == '.'
                            }
                        },
                        label = {
                            Text(t(urdu, "شامل کرنے کی رقم", "Add Cash Amount"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal
                        )
                    )

                    Button(
                        onClick = {
                            scope.launch {
                                busy = true
                                message = ""

                                try {
                                    val amount = addAmount.toDoubleOrNull()
                                        ?: error(
                                            t(urdu, "درست رقم لکھیں۔", "Enter a valid amount.")
                                        )

                                    require(amount > 0) {
                                        t(urdu, "رقم صفر سے زیادہ ہونی چاہیے۔", "Amount must be greater than zero.")
                                    }

                                    db.collection("depositRequests")
                                        .add(
                                            mapOf(
                                                "uid" to user.uid,
                                                "email" to (user.email ?: ""),
                                                "amount" to amount,
                                                "status" to "pending",
                                                "createdAt" to System.currentTimeMillis()
                                            )
                                        )
                                        .awaitCompat()

                                    message = t(
                                        urdu,
                                        "رقم شامل کرنے کی درخواست بھیج دی گئی ہے۔ منظوری کے بعد بیلنس بڑھے گا۔",
                                        "Deposit request submitted. Balance changes after approval."
                                    )

                                    addAmount = ""

                                } catch (e: Exception) {
                                    message = errorMessage(e, urdu)
                                }

                                busy = false
                            }
                        },
                        enabled = !busy &&
                            addAmount.toDoubleOrNull()?.let { it > 0 } == true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(t(urdu, "رقم شامل کرنے کی درخواست", "Add Cash Request"))
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = White)
            ) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {

                    Text(
                        t(urdu, "رقم نکالیں", "Withdraw"),
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextField(
                        value = withdrawAmount,
                        onValueChange = {
                            withdrawAmount = it.filter { c ->
                                c.isDigit() || c == '.'
                            }
                        },
                        label = {
                            Text(t(urdu, "نکالنے کی رقم", "Withdraw Amount"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal
                        )
                    )

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                message = ""

                                try {
                                    val amount = withdrawAmount.toDoubleOrNull()
                                        ?: error(
                                            t(urdu, "درست رقم لکھیں۔", "Enter a valid amount.")
                                        )

                                    require(amount > 0) {
                                        t(urdu, "رقم صفر سے زیادہ ہونی چاہیے۔", "Amount must be greater than zero.")
                                    }

                                    val request = db
                                        .collection("withdrawRequests")
                                        .document()

                                    val now = System.currentTimeMillis()

                                    db.runTransaction { transaction ->

                                        val userRef = db.collection("users")
                                            .document(user.uid)

                                        val currentBalance = numberValue(
                                            transaction.get(userRef).get("balance")
                                        )

                                        if (currentBalance < amount) {
                                            error(
                                                t(urdu, "والٹ بیلنس ناکافی ہے۔", "Insufficient wallet balance.")
                                            )
                                        }

                                        transaction.update(
                                            userRef,
                                            "balance",
                                            currentBalance - amount
                                        )

                                        transaction.set(
                                            request,
                                            mapOf(
                                                "uid" to user.uid,
                                                "email" to (user.email ?: ""),
                                                "amount" to amount,
                                                "status" to "pending",
                                                "createdAt" to now
                                            )
                                        )

                                        transaction.set(
                                            userRef.collection("walletTransactions")
                                                .document(request.id),
                                            mapOf(
                                                "type" to "Withdraw",
                                                "amount" to amount,
                                                "otherEmail" to "",
                                                "status" to "pending",
                                                "createdAt" to now
                                            )
                                        )

                                        null
                                    }.awaitCompat()

                                    message = t(
                                        urdu,
                                        "رقم نکالنے کی درخواست بھیج دی گئی ہے۔",
                                        "Withdrawal request submitted."
                                    )

                                    withdrawAmount = ""

                                } catch (e: Exception) {
                                    message = errorMessage(e, urdu)
                                }

                                busy = false
                            }
                        },
                        enabled = !busy &&
                            withdrawAmount.toDoubleOrNull()?.let { it > 0 } == true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(t(urdu, "رقم نکالنے کی درخواست", "Withdraw Request"))
                    }
                }
            }
        }

        if (busy) {
            item {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }

        if (message.isNotBlank()) {
            item {
                Text(message, color = Green)
            }
        }

        item {
            Text(
                t(urdu, "والٹ کی تاریخ", "Wallet History"),
                fontWeight = FontWeight.Bold,
                color = Navy
            )
        }

        if (txs.isEmpty()) {
            item {
                Text(
                    t(urdu, "ابھی والٹ کا کوئی ریکارڈ نہیں ہے۔", "No wallet transactions yet."),
                    color = Gray
                )
            }
        }

        items(txs, key = { it.id }) { tx ->

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = White)
            ) {
                Row(
                    modifier = Modifier
                        .padding(14.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    Column(Modifier.weight(1f)) {

                        Text(
                            when (tx.type) {
                                "Sent" -> t(urdu, "بھیجی گئی رقم", "Money Sent")
                                "Received" -> t(urdu, "موصول شدہ رقم", "Money Received")
                                "Withdraw" -> t(urdu, "رقم نکالنے کی درخواست", "Withdraw")
                                else -> tx.type
                            },
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            tx.otherEmail,
                            color = Gray
                        )

                        Text(
                            when (tx.status) {
                                "completed" -> t(urdu, "مکمل", "Completed")
                                "pending" -> t(urdu, "زیر التواء", "Pending")
                                else -> tx.status
                            } + " • " + dateText(tx.createdAt),
                            color = Gray
                        )
                    }

                    Text(
                        "Rs " + money(tx.amount),
                        fontWeight = FontWeight.Bold,
                        color = Navy
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(30.dp))
        }
    }
}

/* ---------------------------------------------------------
   ADD TRANSACTION DIALOG
--------------------------------------------------------- */

@Composable
private fun AddDialog(
    urdu: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, Double, String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("Expense") }
    var category by remember { mutableStateOf("Other") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(t(urdu, "نیا ریکارڈ شامل کریں", "Add New Transaction"))
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(t(urdu, "عنوان", "Title"))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = amount,
                    onValueChange = {
                        amount = it.filter { c ->
                            c.isDigit() || c == '.'
                        }
                    },
                    label = {
                        Text(t(urdu, "رقم", "Amount"))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal
                    )
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {

                    FilterChip(
                        selected = kind == "Income",
                        onClick = { kind = "Income" },
                        label = {
                            Text(t(urdu, "آمدن", "Income"))
                        }
                    )

                    FilterChip(
                        selected = kind == "Expense",
                        onClick = { kind = "Expense" },
                        label = {
                            Text(t(urdu, "خرچ", "Expense"))
                        }
                    )
                }

                Text(
                    t(urdu, "زمرہ منتخب کریں", "Select Category"),
                    fontWeight = FontWeight.Bold
                )

                listOf(
                    "Food",
                    "Travel",
                    "Bills",
                    "Shopping",
                    "Health",
                    "Education",
                    "Other"
                ).chunked(3).forEach { group ->

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        group.forEach { item ->
                            FilterChip(
                                selected = category == item,
                                onClick = { category = item },
                                label = { Text(item) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = amount.toDoubleOrNull() ?: 0.0

                    if (title.isNotBlank() && value > 0) {
                        onSave(title.trim(), value, kind, category)
                    }
                },
                enabled = title.isNotBlank() &&
                    amount.toDoubleOrNull()?.let { it > 0 } == true
            ) {
                Text(t(urdu, "محفوظ کریں", "Save"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(t(urdu, "منسوخ کریں", "Cancel"))
            }
        }
    )
}

/* ---------------------------------------------------------
   INFO CARD
--------------------------------------------------------- */

@Composable
private fun InfoCard(
    title: String,
    value: String,
    color: Color
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = White)
    ) {
        Column(
            Modifier.padding(18.dp)
        ) {

            Text(
                title,
                color = Gray
            )

            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}
