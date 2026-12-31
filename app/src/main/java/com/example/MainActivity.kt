package com.example

import android.os.Bundle
import android.util.Log
import android.widget.Toast
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.OTEntry
import com.example.data.UserMonthSettings
import com.example.ui.theme.MyApplicationTheme
import com.example.util.DateUtils
import com.example.util.MonthDay
import com.example.viewmodel.*
import kotlinx.coroutines.launch
import java.util.*

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Check compilation
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->
                    OvertimeApp(
                        viewModel = viewModel,
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OvertimeApp(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activeUser by viewModel.activeUser.collectAsStateWithLifecycle()
    val year by viewModel.currentYear.collectAsStateWithLifecycle()
    val month by viewModel.currentMonth.collectAsStateWithLifecycle()
    val day by viewModel.currentDay.collectAsStateWithLifecycle()
    val includeNightBill by viewModel.includeNightBill.collectAsStateWithLifecycle()
    val includeNastaBill by viewModel.includeNastaBill.collectAsStateWithLifecycle()
    val excludeAdvance by viewModel.excludeAdvance.collectAsStateWithLifecycle()

    val otEntries by viewModel.otEntries.collectAsStateWithLifecycle()
    val calculations by viewModel.calculations.collectAsStateWithLifecycle()
    val settings by viewModel.currentSettings.collectAsStateWithLifecycle()

    // Firebase auth setup
    val auth = remember {
        try {
            val appContext = context.applicationContext
            val apps = com.google.firebase.FirebaseApp.getApps(appContext)
            if (apps.isNotEmpty()) {
                val current = com.google.firebase.FirebaseApp.getInstance()
                if (current.options.projectId != "master-63") {
                    current.delete()
                }
            }
            if (com.google.firebase.FirebaseApp.getApps(appContext).isEmpty()) {
                val options = com.google.firebase.FirebaseOptions.Builder()
                    .setApiKey("AIzaSyBrj7GIIcSWZE0LTaT_qKXGinU1LECaiHc")
                    .setApplicationId("1:130566504336:android:fc5204c48ff28b03587d15")
                    .setProjectId("master-63")
                    .setStorageBucket("master-63.firebasestorage.app")
                    .build()
                com.google.firebase.FirebaseApp.initializeApp(appContext, options)
            }
            com.google.firebase.auth.FirebaseAuth.getInstance()
        } catch (e: Exception) {
            null
        }
    }

    val defaultWebClientId = "130566504336-0atgbvgvnc4o1og1tanifnl8ot2a1od5.apps.googleusercontent.com"
    val sharedPref = remember { context.applicationContext.getSharedPreferences("google_auth_prefs", Context.MODE_PRIVATE) }
    var webClientId by remember {
        val saved = sharedPref.getString("web_client_id", null)
        val initialId = if (saved == null || saved.contains("989102272624")) {
            sharedPref.edit().putString("web_client_id", defaultWebClientId).apply()
            defaultWebClientId
        } else {
            saved
        }
        mutableStateOf(initialId)
    }
    var authUser by remember { mutableStateOf<AppAuthUser?>(null) }
    var authErrorMessage by remember { mutableStateOf<String?>(null) }

    val gso = remember(webClientId) {
        com.google.android.gms.auth.api.signin.GoogleSignInOptions.Builder(com.google.android.gms.auth.api.signin.GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()
    }
    val googleSignInClient = remember(gso) {
        com.google.android.gms.auth.api.signin.GoogleSignIn.getClient(context, gso)
    }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        try {
            val task = com.google.android.gms.auth.api.signin.GoogleSignIn.getSignedInAccountFromIntent(result.data)
            val account = task.getResult(com.google.android.gms.common.api.ApiException::class.java)
            val idToken = account?.idToken
            if (idToken != null && auth != null) {
                val credential = com.google.firebase.auth.GoogleAuthProvider.getCredential(idToken, null)
                auth.signInWithCredential(credential)
                    .addOnCompleteListener { authTask ->
                        if (authTask.isSuccessful) {
                            val user = auth.currentUser
                            if (user != null) {
                                val loggedUser = AppAuthUser(
                                    uid = user.uid,
                                    displayName = user.displayName ?: "Google User",
                                    email = user.email ?: "",
                                    photoUrl = user.photoUrl?.toString(),
                                    isSimulated = false
                                )
                                authUser = loggedUser
                                viewModel.selectUser("google_${user.uid}")
                            }
                        } else {
                            authErrorMessage = authTask.exception?.localizedMessage ?: "Firebase Sign-In failed"
                        }
                    }
            } else {
                authErrorMessage = "Could not retrieve Identity ID token. Verify Web Client ID."
            }
        } catch (e: Exception) {
            if (e is com.google.android.gms.common.api.ApiException) {
                if (e.statusCode == 10) {
                    authErrorMessage = "Google Sign-In Failed (Error 10: DEVELOPER_ERROR): Firebase Console-এ SHA-1 ফিঙ্গারপ্রিন্ট মিসম্যাচ! নিশ্চিত করুন Firebase-এ এই SHA-1 যুক্ত আছে:\n32:D6:6F:5A:C2:B7:CC:0B:95:28:2F:8C:FB:AE:D4:AB:9F:82:F7:E8"
                } else {
                    authErrorMessage = "Google Sign-In failed (Code ${e.statusCode}): ${e.localizedMessage}"
                }
            } else {
                authErrorMessage = "Google Sign-In failed: ${e.localizedMessage}"
            }
        }
    }

    LaunchedEffect(auth) {
        if (auth != null) {
            val fbUser = auth.currentUser
            if (fbUser != null) {
                authUser = AppAuthUser(
                    uid = fbUser.uid,
                    displayName = fbUser.displayName ?: "Google User",
                    email = fbUser.email ?: "",
                    photoUrl = fbUser.photoUrl?.toString(),
                    isSimulated = false
                )
                viewModel.selectUser("google_${fbUser.uid}")
            }
        }
    }

    val scope = rememberCoroutineScope()
    var isSyncingBackground by remember { mutableStateOf(false) }

    DisposableEffect(authUser) {
        val user = authUser
        if (user == null || user.isSimulated) {
            onDispose {}
        } else {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            
            // Trigger an immediate background sync when logging in or starting the app with an existing session
            scope.launch {
                if (!isSyncingBackground) {
                    isSyncingBackground = true
                    try {
                        com.example.util.FirebaseSyncHelper.syncAll(context, "google_${user.uid}") { _ -> }
                        Log.d("AutoSync", "Auto background sync completed on user loaded")
                    } catch (e: Exception) {
                        Log.e("AutoSync", "Auto background sync failed on user loaded", e)
                    } finally {
                        isSyncingBackground = false
                    }
                }
            }

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    scope.launch {
                        if (!isSyncingBackground) {
                            isSyncingBackground = true
                            try {
                                com.example.util.FirebaseSyncHelper.syncAll(context, "google_${user.uid}") { _ -> }
                                Log.d("AutoSync", "Auto background sync succeeded after network available")
                            } catch (e: Exception) {
                                Log.e("AutoSync", "Auto background sync failed after network available", e)
                            } finally {
                                isSyncingBackground = false
                            }
                        }
                    }
                }
            }

            try {
                connectivityManager.registerDefaultNetworkCallback(callback)
            } catch (e: Exception) {
                Log.e("AutoSync", "Failed to register network callback", e)
            }

            onDispose {
                try {
                    connectivityManager.unregisterNetworkCallback(callback)
                } catch (e: Exception) {}
            }
        }
    }

    // Sync active user & daily reminder schedule
    LaunchedEffect(activeUser) {
        com.example.util.ReminderHelper.saveActiveUser(context, activeUser)
    }
    LaunchedEffect(Unit) {
        if (com.example.util.ReminderHelper.isEnabled(context)) {
            com.example.util.ReminderHelper.scheduleDailyReminder(
                context,
                com.example.util.ReminderHelper.getHour(context),
                com.example.util.ReminderHelper.getMinute(context)
            )
        }
    }

    // Dialog state (Field Visibility now carries forward per-month via UserMonthSettings)
    val displaySettings = remember(
        settings.showAbsentDeduction,
        settings.showAdvance,
        settings.showOtSalary,
        settings.showNightBill
    ) {
        DisplayFieldSettings(
            showAbsentDeduction = settings.showAbsentDeduction,
            showAdvance = settings.showAdvance,
            showOtSalary = settings.showOtSalary,
            showNightBill = settings.showNightBill,
            showBonus = true,
            showOtRate = true,
            showSalary = true
        )
    }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showDeveloperDialog by remember { mutableStateOf(false) }
    var customProfileUpdateKey by remember { mutableStateOf(System.currentTimeMillis()) }
    var showAppSettingsDialog by remember { mutableStateOf(false) }
    var showUserGuideScreen by remember { mutableStateOf(false) }
    var editingDay by remember { mutableStateOf<MonthDay?>(null) }
    var activeEditDialog by remember { mutableStateOf<String?>(null) } // "salary", "bonus", "advance"
    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
    var deletingDayForConfirmation by remember { mutableStateOf<MonthDay?>(null) }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let {
            scope.launch {
                try {
                    val backupJson = viewModel.exportBackupJson()
                    if (backupJson != null) {
                        context.contentResolver.openOutputStream(it)?.use { outputStream ->
                            outputStream.write(backupJson.toByteArray(Charsets.UTF_8))
                        }
                    } else {
                        Toast.makeText(context, "Error creating backup file", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Error saving backup: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            scope.launch {
                try {
                    val inputStream = context.contentResolver.openInputStream(it)
                    val jsonString = inputStream?.bufferedReader(Charsets.UTF_8)?.use { reader -> reader.readText() }
                    if (jsonString != null) {
                        val success = viewModel.importBackupJson(jsonString)
                        if (success) {
                            // No success Toast
                        } else {
                            Toast.makeText(context, "Restore failed! Please select a valid backup file.", Toast.LENGTH_LONG).show()
                        }
                    } else {
                        Toast.makeText(context, "Could not read backup file!", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Invalid backup data or error: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // Days in current month
    val monthDays = remember(year, month) {
        DateUtils.getDaysInMonth(year, month)
    }

    // Map database list to look up by dateString
    val entriesMap = remember(otEntries) {
        otEntries.associateBy { it.dateString }
    }

    // Detailed day editor
    editingDay?.let { mDay ->
        val hasExistingEntry = entriesMap[mDay.dateString] != null
        val existingEntry = entriesMap[mDay.dateString] ?: OTEntry(
            userId = activeUser,
            dateString = mDay.dateString
        )
        EditOTEntryDialog(
            day = mDay,
            entry = existingEntry,
            hasExistingEntry = hasExistingEntry,
            customizeNightBill = settings.customizeNightBill,
            customizeNastaBill = settings.customizeNastaBill,
            onDismiss = { editingDay = null },
            onSave = { updatedEntry, shouldDelete ->
                if (shouldDelete) {
                    viewModel.deleteOTEntry(updatedEntry.dateString)
                } else {
                    viewModel.saveOTEntry(
                        dateString = updatedEntry.dateString,
                        otHour = updatedEntry.otHour,
                        isHoliday = updatedEntry.isHoliday,
                        isAbsent = updatedEntry.isAbsent,
                        notes = updatedEntry.notes,
                        nightBill = updatedEntry.nightBill,
                        nastaBill = updatedEntry.nastaBill
                    )
                }
                editingDay = null
            }
        )
    }

    // Settings prompt dialog wrapper
    when (activeEditDialog) {
        "salary", "basic" -> {
            EditSalaryAndBasicDialog(
                initialSalary = settings.salary,
                initialBasic = settings.basic,
                onDismiss = { activeEditDialog = null },
                onSave = { newSalary, newBasic ->
                    viewModel.updateSalaryAndBasic(newSalary, newBasic)
                    activeEditDialog = null
                }
            )
        }
        "bonus" -> {
            EditValueDialog(
                title = "Bonus Edit",
                prompt = "নতুন Bonus পরিমাণ দিন",
                initialValue = settings.bonus,
                onDismiss = { activeEditDialog = null },
                onSave = { newValue ->
                    viewModel.updateBonus(newValue)
                    activeEditDialog = null
                }
            )
        }
        "advance" -> {
            EditValueDialog(
                title = "Advance Edit",
                prompt = "নতুন Advance পরিমাণ দিন",
                initialValue = settings.advance,
                onDismiss = { activeEditDialog = null },
                onSave = { newValue ->
                    viewModel.updateAdvance(newValue)
                    activeEditDialog = null
                }
            )
        }
        "ot_rate" -> {
            EditOtRateDialog(
                settings = settings,
                onDismiss = { activeEditDialog = null },
                onSave = { useAutomated, customRate, formula ->
                    viewModel.updateOtRateSettings(
                        useAutomated = useAutomated,
                        customRate = customRate,
                        formula = formula
                    )
                    activeEditDialog = null
                }
            )
        }
        "absent_deduction" -> {
            EditAbsentDeductionDialog(
                settings = settings,
                absentCount = calculations.absentCount,
                onDismiss = { activeEditDialog = null },
                onSave = { useAutomated, customPerDay ->
                    viewModel.updateAbsentDeductionSettings(
                        useAutomated = useAutomated,
                        customPerDay = customPerDay
                    )
                    activeEditDialog = null
                }
            )
        }
    }

    if (deletingDayForConfirmation != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deletingDayForConfirmation = null },
            title = {
                Text(
                    text = "হিসাব মুছে ফেলুন",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = Color(0xFFC0392B)
                )
            },
            text = {
                val messageText = "${deletingDayForConfirmation?.dayOfMonth} তারিখের (${deletingDayForConfirmation?.dayNameBengali}) হিসাবটি মুছে ফেলতে চান?"
                Text(
                    text = messageText,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingDayForConfirmation?.let { mDay ->
                            viewModel.deleteOTEntry(mDay.dateString)
                        }
                        deletingDayForConfirmation = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE74C3C))
                ) {
                    Text("হ্যাঁ, ডিলিট করুন", color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { deletingDayForConfirmation = null }
                ) {
                    Text("বাতিল", color = Color.Gray)
                }
            },
            containerColor = Color.White,
            shape = RoundedCornerShape(12.dp)
        )
    }

    if (showProfileDialog) {
        UserProfileDialog(
            authUser = authUser,
            webClientId = webClientId,
            authErrorMessage = authErrorMessage,
            customProfileUpdateKey = customProfileUpdateKey,
            onProfileImageUpdated = {
                customProfileUpdateKey = System.currentTimeMillis()
            },
            onSignInClick = {
                authErrorMessage = null
                try {
                    val signInIntent = googleSignInClient.signInIntent
                    googleSignInLauncher.launch(signInIntent)
                } catch (e: Exception) {
                    authErrorMessage = "Launcher error: ${e.localizedMessage}"
                }
            },
            onSimulateSignIn = { name, email ->
                authErrorMessage = null
                val dummyUser = AppAuthUser(
                    uid = "simulation_user",
                    displayName = name,
                    email = email,
                    photoUrl = null,
                    isSimulated = true
                )
                authUser = dummyUser
                viewModel.selectUser("google_${dummyUser.uid}")
            },
            onSignOutClick = {
                authErrorMessage = null
                authUser = null
                viewModel.selectUser("user1")
                try {
                    auth?.signOut()
                    googleSignInClient.signOut()
                } catch (e: Exception) {}
            },
            onClientIdChange = { newId ->
                webClientId = newId
                sharedPref.edit().putString("web_client_id", newId).apply()
            },
            onDismissRequest = { showProfileDialog = false }
        )
    }

    if (showAppSettingsDialog) {
        AppSettingsDialog(
            currentDisplaySettings = displaySettings,
            currentOffDayOfWeek = settings.offDayOfWeek,
            currentCustomizeNightBill = settings.customizeNightBill,
            currentCustomizeNastaBill = settings.customizeNastaBill,
            onDismissRequest = { showAppSettingsDialog = false },
            onSave = { updatedSettings, offDayOfWeek, customizeNightBill, customizeNastaBill ->
                viewModel.updateAppSettings(
                    showAbsentDeduction = updatedSettings.showAbsentDeduction,
                    showAdvance = updatedSettings.showAdvance,
                    showOtSalary = updatedSettings.showOtSalary,
                    showNightBill = updatedSettings.showNightBill,
                    offDayOfWeek = offDayOfWeek,
                    customizeNightBill = customizeNightBill,
                    customizeNastaBill = customizeNastaBill
                )
                showAppSettingsDialog = false
            },
            onOpenUserGuide = {
                showAppSettingsDialog = false
                showUserGuideScreen = true
            }
        )
    }

    if (showDeveloperDialog) {
        DeveloperInfoDialog(
            onDismissRequest = { showDeveloperDialog = false }
        )
    }

    if (showUserGuideScreen) {
        com.example.ui.UserManualGuideScreen(
            onBack = { showUserGuideScreen = false },
            modifier = modifier
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF4F6FB))
            .verticalScroll(rememberScrollState())
    ) {
        // --- CUSTOM GREEN BANNER (HTML: hh) ---
        HeaderBanner(
            authUser = authUser,
            customProfileUpdateKey = customProfileUpdateKey,
            onProfileClick = { showProfileDialog = true },
            onSettingsClick = { showAppSettingsDialog = true },
            onDeveloperClick = { showDeveloperDialog = true }
        )

        // --- CONTROLS SECTION (HTML: controls) ---
        ControlsSection(
            activeUser = activeUser,
            onUserSelect = { viewModel.selectUser(it) },
            authUser = authUser,
            year = year,
            month = month,
            onYearChange = { viewModel.currentYear.value = it },
            onMonthChange = { viewModel.currentMonth.value = it }
        )

        // --- DATA TABLE SECTION (HTML: table) ---
        DataTableSubsection(
            monthDays = monthDays,
            entriesMap = entriesMap,
            calculations = calculations,
            offDayOfWeek = settings.offDayOfWeek,
            customizeNightBill = settings.customizeNightBill,
            customizeNastaBill = settings.customizeNastaBill,
            onRowDoubleClick = { mDay ->
                editingDay = mDay
            },
            onRowLongClick = { mDay ->
                if (entriesMap[mDay.dateString] != null) {
                    deletingDayForConfirmation = mDay
                } else {
                    Toast.makeText(context, "শুধুমাত্র ওটি বা তথ্য ইনপুট করা দিনগুলো ডিলিট করা যাবে", Toast.LENGTH_SHORT).show()
                }
            }
        )

        Spacer(modifier = Modifier.height(16.dp))

        // --- SALARY BOX DETAILS WIDGET (HTML: salaryBox) ---
        SalarySettingsWidget(
            settings = settings,
            calculations = calculations,
            includeNightBill = includeNightBill,
            includeNastaBill = includeNastaBill,
            excludeAdvance = excludeAdvance,
            displayFieldSettings = displaySettings,
            onEditSalary = { activeEditDialog = "salary" },
            onEditBonus = { activeEditDialog = "bonus" },
            onEditAdvance = { activeEditDialog = "advance" },
            onEditOtRate = { activeEditDialog = "ot_rate" },
            onEditAbsentDeduction = { activeEditDialog = "absent_deduction" },
            onToggleNightBill = { viewModel.toggleNightBill() },
            onToggleNastaBill = { viewModel.toggleNastaBill() },
            onToggleExcludeAdvance = { viewModel.toggleExcludeAdvance() }
        )

        Spacer(modifier = Modifier.height(16.dp))

        // --- BACKUP & RESTORE SECTION ---
        BackupRestoreSection(
            onBackupFile = {
                scope.launch {
                    try {
                        createDocumentLauncher.launch("overtime_backup_${System.currentTimeMillis()}.json")
                    } catch (e: Exception) {
                        Toast.makeText(context, "ডাউনলোড অপশন খুলতে ব্যর্থ: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onRestoreFile = {
                scope.launch {
                    try {
                        openDocumentLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*"))
                    } catch (e: Exception) {
                        Toast.makeText(context, "ফাইল সিলেক্টর খুলতে ব্যর্থ: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

// Profile Avatar with offline caching and "H" fallback
@Composable
fun ProfileAvatar(
    imageUrl: String?,
    letter: String = "H",
    customProfileUpdateKey: Long = 0L,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var isImageError by remember { mutableStateOf(false) }
    val customFile = remember(customProfileUpdateKey) {
        java.io.File(context.filesDir, "custom_profile.jpg")
    }
    val localImageExists = remember(customFile, customProfileUpdateKey) {
        customFile.exists()
    }

    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .border(2.dp, Color.White, androidx.compose.foundation.shape.CircleShape)
            .background(Color.White.copy(alpha = 0.25f))
            .clickable { onClick() }, // Modern soft transparent white overlay clickable
        contentAlignment = Alignment.Center
    ) {
        if (!imageUrl.isNullOrEmpty()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(imageUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = "Profile Picture",
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = {
                    isImageError = true
                },
                onSuccess = {
                    isImageError = false
                }
            )
        } else if (localImageExists) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(customFile)
                    .memoryCachePolicy(coil.request.CachePolicy.DISABLED)
                    .diskCachePolicy(coil.request.CachePolicy.DISABLED)
                    .crossfade(true)
                    .build(),
                contentDescription = "Custom Local Profile Picture",
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = "H",
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }
    }
}

// Banner Section
@Composable
fun HeaderBanner(
    authUser: AppAuthUser?,
    customProfileUpdateKey: Long = 0L,
    onProfileClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onDeveloperClick: () -> Unit
) {
    val gradientBrush = Brush.verticalGradient(
        colors = listOf(Color(0xFF1ABC9C), Color(0xFF16A085))
    )
    Card(
        shape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .background(gradientBrush)
            .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(
                onClick = onDeveloperClick,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = "App Developer Info Menu",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .padding(start = 40.dp, end = 40.dp), // Padding on both sides for Menu and Settings buttons
                horizontalArrangement = Arrangement.Center
            ) {
                ProfileAvatar(
                    imageUrl = authUser?.photoUrl,
                    letter = if (!authUser?.displayName.isNullOrBlank()) authUser.displayName.trim().take(1).uppercase() else "H",
                    customProfileUpdateKey = customProfileUpdateKey,
                    onClick = onProfileClick
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    horizontalAlignment = Alignment.Start
                ) {
                    Text(
                        text = "OVERTIME DETAILS",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        color = Color.White,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = "© Hridoy Hasan Yeasin",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.85f),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

// Selector buttons & Instant hours entry (HTML: controls)
@Composable
fun ControlsSection(
    activeUser: String,
    onUserSelect: (String) -> Unit,
    authUser: AppAuthUser?,
    year: Int,
    month: Int,
    onYearChange: (Int) -> Unit,
    onMonthChange: (Int) -> Unit
) {
    // Dropdown lists
    var yearExpanded by remember { mutableStateOf(false) }
    var monthExpanded by remember { mutableStateOf(false) }

    val years = remember(year) { (minOf(2026, year)..maxOf(2100, year)).toList() }
    val yearMenuScrollState = rememberScrollState()
    val yearItemHeight = 48.dp
    val yearItemHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { yearItemHeight.roundToPx() }
    LaunchedEffect(yearExpanded, year) {
        if (yearExpanded) {
            val idx = years.indexOf(year).coerceAtLeast(0)
            yearMenuScrollState.scrollTo(idx * yearItemHeightPx)
        }
    }
    val monthsBengaliEnglish = listOf(
        "January" to "জানুয়ারি", "February" to "ফেব্রুয়ারি", "March" to "মার্চ",
        "April" to "এপ্রিল", "May" to "মে", "June" to "জুন",
        "July" to "জুলাই", "August" to "আগস্ট", "September" to "সেপ্টেম্বর",
        "October" to "অক্টোবর", "November" to "নভেম্বর", "December" to "ডিসেম্বর"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Dropdown controls row aligning User, Year, and Month filters
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // User dropdown selection
            var userExpanded by remember { mutableStateOf(false) }
            val standardUsers = mapOf("user1" to "User 1", "user2" to "User 2", "user3" to "User 3")
            val userNames = remember(authUser) {
                if (authUser != null) {
                    val googleDisplayName = when {
                        authUser.displayName.isNotBlank() -> authUser.displayName
                        authUser.email.isNotBlank() -> authUser.email.substringBefore("@")
                        else -> "Google User"
                    }
                    standardUsers + mapOf("google_${authUser.uid}" to googleDisplayName)
                } else {
                    standardUsers
                }
            }
            val userList = remember(authUser) {
                if (authUser != null) {
                    listOf("user1", "user2", "user3", "google_${authUser.uid}")
                } else {
                    listOf("user1", "user2", "user3")
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                OutlinedButton(
                    onClick = { userExpanded = true },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    border = BorderStroke(1.2.dp, Color(0xFF3498DB)),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(42.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val activeDisplayName = userNames[activeUser]
                            ?: if (activeUser.startsWith("google_")) {
                                authUser?.displayName?.takeIf { it.isNotBlank() }
                                    ?: authUser?.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                                    ?: "Google User"
                            } else "User"
                        Text(
                            text = activeDisplayName,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF3498DB),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Select User",
                            tint = Color(0xFF3498DB),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = userExpanded,
                    onDismissRequest = { userExpanded = false }
                ) {
                    userList.forEach { userId ->
                        DropdownMenuItem(
                            text = { Text(userNames[userId] ?: "", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                            onClick = {
                                onUserSelect(userId)
                                userExpanded = false
                            }
                        )
                    }
                }
            }

            // Year Selector
            Box(modifier = Modifier.width(62.dp)) {
                OutlinedButton(
                    onClick = { yearExpanded = true },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 3.dp, vertical = 0.dp),
                    border = BorderStroke(1.dp, Color(0xFFCCCCCC)),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(42.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "$year",
                            fontSize = 12.sp,
                            color = Color.Black,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Select Year",
                            tint = Color.Gray,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = yearExpanded,
                    onDismissRequest = { yearExpanded = false },
                    scrollState = yearMenuScrollState,
                    modifier = Modifier
                        .width(88.dp)
                        .heightIn(max = 256.dp)
                        .background(Color.White)
                ) {
                    years.forEach { y ->
                        val isSelected = y == year
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "$y",
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) Color(0xFF16A085) else Color(0xFF2C3E50),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            },
                            onClick = {
                                onYearChange(y)
                                yearExpanded = false
                            },
                            modifier = Modifier
                                .height(yearItemHeight)
                                .background(if (isSelected) Color(0xFFE0F2F1) else Color.Transparent)
                        )
                    }
                }
            }

            // Month Selector (compact width sized to fit up to "September") with narrow arrows
            Box(modifier = Modifier.width(122.dp)) {
                val barShape = RoundedCornerShape(8.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(barShape)
                        .background(Color.White)
                        .border(1.dp, Color(0xFFCCCCCC), barShape),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Narrow Previous Month Arrow
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(18.dp)
                            .fillMaxHeight()
                            .clickable {
                                if (month > 1) {
                                    onMonthChange(month - 1)
                                } else {
                                    onYearChange(year - 1)
                                    onMonthChange(12)
                                }
                            }
                            .testTag("prev_month_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Previous month",
                            tint = Color(0xFF3498DB),
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(0.8.dp)
                            .fillMaxHeight()
                            .background(Color(0xFFE0E0E0))
                    )

                    // Month Dropdown Trigger
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable { monthExpanded = true }
                            .padding(horizontal = 2.dp)
                            .testTag("month_selector_button")
                    ) {
                        Text(
                            text = monthsBengaliEnglish.getOrNull(month - 1)?.first ?: "Month",
                            fontSize = 11.5.sp,
                            color = Color.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Select Month",
                            tint = Color.Gray,
                            modifier = Modifier.size(12.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(0.8.dp)
                            .fillMaxHeight()
                            .background(Color(0xFFE0E0E0))
                    )

                    // Narrow Next Month Arrow
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(18.dp)
                            .fillMaxHeight()
                            .clickable {
                                if (month < 12) {
                                    onMonthChange(month + 1)
                                } else {
                                    onYearChange(year + 1)
                                    onMonthChange(1)
                                }
                            }
                            .testTag("next_month_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next month",
                            tint = Color(0xFF3498DB),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = monthExpanded,
                    onDismissRequest = { monthExpanded = false }
                ) {
                    monthsBengaliEnglish.forEachIndexed { index, pair ->
                        DropdownMenuItem(
                            text = { Text("${pair.first} (${pair.second})", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                            onClick = {
                                onMonthChange(index + 1)
                                monthExpanded = false
                            }
                        )
                    }
                }
            }
        }
    }
}

// Dynamic computed grid report
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DataTableSubsection(
    monthDays: List<MonthDay>,
    entriesMap: Map<String, OTEntry>,
    calculations: SalaryCalculations,
    offDayOfWeek: Int = Calendar.FRIDAY,
    customizeNightBill: Boolean = false,
    customizeNastaBill: Boolean = false,
    onRowDoubleClick: (MonthDay) -> Unit,
    onRowLongClick: (MonthDay) -> Unit
) {
    val bothBillsEnabled = customizeNightBill && customizeNastaBill
    val oneBillEnabled = customizeNightBill || customizeNastaBill
    val dateWeight = when {
        bothBillsEnabled -> 0.65f
        oneBillEnabled -> 0.7f
        else -> 0.8f
    }
    val dayWeight = if (bothBillsEnabled) 1.15f else 1.2f
    val otWeight = when {
        bothBillsEnabled -> 0.55f
        oneBillEnabled -> 0.6f
        else -> 0.8f
    }
    val gotWeight = otWeight
    val eotWeight = otWeight
    val nbWeight = when {
        bothBillsEnabled -> 0.7f
        customizeNightBill -> 0.8f
        else -> 0f
    }
    val nastaWeight = when {
        bothBillsEnabled -> 0.7f
        customizeNastaBill -> 0.8f
        else -> 0f
    }
    val mergedDataWeight = otWeight + gotWeight + eotWeight + nbWeight + nastaWeight
    val footerLabelWeight = dateWeight + dayWeight
    val rowHorizontalPadding = if (bothBillsEnabled) 8.dp else 12.dp
    val headerFontSize = when {
        bothBillsEnabled -> 11.sp
        oneBillEnabled -> 12.sp
        else -> 13.sp
    }
    val cellFontSize = when {
        bothBillsEnabled -> 11.sp
        oneBillEnabled -> 12.sp
        else -> 13.sp
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Table Header block (Custom styled)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF3498DB))
                    .padding(vertical = 10.dp, horizontal = rowHorizontalPadding)
            ) {
                Text("তারিখ", color = Color.White, fontWeight = FontWeight.Bold, fontSize = headerFontSize, textAlign = TextAlign.Center, modifier = Modifier.weight(dateWeight))
                Text("দিন", color = Color.White, fontWeight = FontWeight.Bold, fontSize = headerFontSize, textAlign = TextAlign.Start, modifier = Modifier.weight(dayWeight))
                Text("OT", color = Color.White, fontWeight = FontWeight.Bold, fontSize = headerFontSize, textAlign = TextAlign.Center, modifier = Modifier.weight(otWeight))
                Text("GOT", color = Color.White, fontWeight = FontWeight.Bold, fontSize = headerFontSize, textAlign = TextAlign.Center, modifier = Modifier.weight(gotWeight))
                Text("EOT", color = Color.White, fontWeight = FontWeight.Bold, fontSize = headerFontSize, textAlign = TextAlign.Center, modifier = Modifier.weight(eotWeight))
                if (customizeNightBill) {
                    Text("Night", color = Color.White, fontWeight = FontWeight.Bold, fontSize = headerFontSize, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(nbWeight))
                }
                if (customizeNastaBill) {
                    Text("Others", color = Color.White, fontWeight = FontWeight.Bold, fontSize = headerFontSize, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(nastaWeight))
                }
            }

            // Scrollable day records column
            val todayString = remember { DateUtils.getCurrentDateString() }

            Column(modifier = Modifier.fillMaxWidth()) {
                monthDays.forEach { day ->
                    val entry = entriesMap[day.dateString]
                    val isWeekend = day.dayOfWeek == offDayOfWeek
                    val isHoliday = entry?.isHoliday == true || (entry == null && isWeekend)
                    val isAbsent = entry?.isAbsent == true
                    val isToday = day.dateString == todayString
                    val isFuture = day.dateString > todayString

                    val rowColor = when {
                        isToday -> Color(0xFFFFF9C4) // Beautiful light soft gold highlight for today
                        isAbsent && (!isFuture || entry != null) -> Color(0xFFFFF1F1) // Red tint for absent
                        isHoliday && (!isFuture || entry != null || isWeekend) -> Color(0xFFD1EED0) // Holiday row background color #d1eed0
                        else -> Color.White
                    }

                    Column(
                        modifier = Modifier
                            .combinedClickable(
                                onClick = { onRowDoubleClick(day) },
                                onDoubleClick = { onRowDoubleClick(day) },
                                onLongClick = { onRowLongClick(day) }
                            )
                            .background(rowColor)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 0.dp, horizontal = rowHorizontalPadding),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Date string with calendar circle if isToday
                            Box(
                                modifier = Modifier.weight(dateWeight),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isToday) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .background(Color(0xFF3498DB), shape = RoundedCornerShape(14.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = String.format(Locale.US, "%02d", day.dayOfMonth),
                                            fontSize = cellFontSize,
                                            fontWeight = FontWeight.ExtraBold,
                                            textAlign = TextAlign.Center,
                                            color = Color.White
                                        )
                                    }
                                } else {
                                    Text(
                                        text = String.format(Locale.US, "%02d", day.dayOfMonth),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        color = Color.DarkGray
                                    )
                                }
                            }

                            // Weekday name
                            Text(
                                text = day.dayNameBengali,
                                fontSize = cellFontSize,
                                color = if (isHoliday && (!isFuture || entry != null || isWeekend)) Color(0xFF345FCE) else Color.Black,
                                fontWeight = if ((isHoliday && (!isFuture || entry != null || isWeekend)) || isToday) FontWeight.Bold else FontWeight.Normal,
                                textAlign = TextAlign.Start,
                                modifier = Modifier.weight(dayWeight),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            // Overtime details list
                            if (isAbsent) {
                                val absentDisplay = entry?.notes?.trim()?.takeIf { it.isNotEmpty() } ?: "অনুপস্থিত"
                                Text(
                                    text = absentDisplay,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.DarkGray,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(mergedDataWeight)
                                )
                            } else if (isHoliday && entry == null) {
                                Text(
                                    text = "ছুটির দিন",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF345FCE),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(mergedDataWeight)
                                )
                            } else if (entry != null && entry.isHoliday) {
                                val holidayDisplay = entry.notes.trim().takeIf { it.isNotEmpty() } ?: "ছুটির দিন"
                                Text(
                                    text = holidayDisplay,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF345FCE),
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(mergedDataWeight)
                                )
                            } else {
                                val otHours = entry?.otHour ?: 0.0
                                val absHours = kotlin.math.abs(otHours)
                                val isNegZero = java.lang.Double.compare(otHours, -0.0) == 0
                                val normalMode = otHours < 0.0 || isNegZero || (isWeekend && otHours == 0.0)
                                val (got, eot) = if (isWeekend && !normalMode) {
                                    Pair(0.0, absHours)
                                } else {
                                    if (absHours <= 2.0) Pair(absHours, 0.0) else Pair(2.0, absHours - 2.0)
                                }

                                val rowAlpha = if (entry != null) 1.0f else 0.5f

                                val otDisplay = if (entry == null) "" else (if (absHours > 0) formatHours(absHours) else "0")
                                val gotDisplay = if (entry == null) "" else (if (got > 0) formatHours(got) else "0")
                                val eotDisplay = if (entry == null) "" else (if (eot > 0) formatHours(eot) else "0")

                                Text(
                                    text = otDisplay,
                                    fontSize = cellFontSize,
                                    textAlign = TextAlign.Center,
                                    color = Color.Black,
                                    modifier = Modifier
                                        .weight(otWeight)
                                        .alpha(rowAlpha)
                                )

                                Text(
                                    text = gotDisplay,
                                    fontSize = cellFontSize,
                                    textAlign = TextAlign.Center,
                                    color = Color.Black,
                                    modifier = Modifier
                                        .weight(gotWeight)
                                        .alpha(rowAlpha)
                                )

                                Text(
                                    text = eotDisplay,
                                    fontSize = cellFontSize,
                                    textAlign = TextAlign.Center,
                                    color = Color.Black,
                                    modifier = Modifier
                                        .weight(eotWeight)
                                        .alpha(rowAlpha)
                                )

                                if (customizeNightBill) {
                                    val nbDisplay = if (entry == null) {
                                        ""
                                    } else if (entry.nightBill > 0.0) {
                                        formatHours(entry.nightBill)
                                    } else {
                                        "0"
                                    }
                                    Text(
                                        text = nbDisplay,
                                        fontSize = cellFontSize,
                                        textAlign = TextAlign.Center,
                                        color = if (entry != null && entry.nightBill > 0.0) Color(0xFFE67E22) else Color.Black,
                                        fontWeight = if (entry != null && entry.nightBill > 0.0) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier
                                            .weight(nbWeight)
                                            .alpha(rowAlpha)
                                    )
                                }

                                if (customizeNastaBill) {
                                    val nastaDisplay = if (entry == null) {
                                        ""
                                    } else if (entry.nastaBill > 0.0) {
                                        formatHours(entry.nastaBill)
                                    } else {
                                        "0"
                                    }
                                    Text(
                                        text = nastaDisplay,
                                        fontSize = cellFontSize,
                                        textAlign = TextAlign.Center,
                                        color = if (entry != null && entry.nastaBill > 0.0) Color(0xFF00897B) else Color.Black,
                                        fontWeight = if (entry != null && entry.nastaBill > 0.0) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier
                                            .weight(nastaWeight)
                                            .alpha(rowAlpha)
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = Color(0xFFECEFF1))
                    }
                }
            }

            // Footer dynamic sum labels
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFE0F7FA))
                    .padding(vertical = 12.dp, horizontal = rowHorizontalPadding),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Total Hours",
                    fontWeight = FontWeight.Bold,
                    fontSize = cellFontSize,
                    color = Color.Black,
                    modifier = Modifier.weight(footerLabelWeight)
                )

                Text(
                    text = formatHours(calculations.totalOT),
                    fontWeight = FontWeight.Bold,
                    fontSize = cellFontSize,
                    textAlign = TextAlign.Center,
                    color = Color.Black,
                    modifier = Modifier.weight(otWeight)
                )

                Text(
                    text = formatHours(calculations.totalGOT),
                    fontWeight = FontWeight.Bold,
                    fontSize = cellFontSize,
                    textAlign = TextAlign.Center,
                    color = Color.Black,
                    modifier = Modifier.weight(gotWeight)
                )

                Text(
                    text = formatHours(calculations.totalEOT),
                    fontWeight = FontWeight.Bold,
                    fontSize = cellFontSize,
                    textAlign = TextAlign.Center,
                    color = Color.Black,
                    modifier = Modifier.weight(eotWeight)
                )

                if (customizeNightBill) {
                    Text(
                        text = formatHours(calculations.nightBill),
                        fontWeight = FontWeight.Bold,
                        fontSize = cellFontSize,
                        textAlign = TextAlign.Center,
                        color = Color(0xFFE67E22),
                        modifier = Modifier.weight(nbWeight)
                    )
                }

                if (customizeNastaBill) {
                    Text(
                        text = formatHours(calculations.nastaBill),
                        fontWeight = FontWeight.Bold,
                        fontSize = cellFontSize,
                        textAlign = TextAlign.Center,
                        color = Color(0xFF00897B),
                        modifier = Modifier.weight(nastaWeight)
                    )
                }
            }
        }
    }
}

// Salary table computations grid
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun SalarySettingsWidget(
    settings: UserMonthSettings,
    calculations: SalaryCalculations,
    includeNightBill: Boolean,
    includeNastaBill: Boolean = true,
    excludeAdvance: Boolean,
    displayFieldSettings: DisplayFieldSettings = DisplayFieldSettings(),
    onEditSalary: () -> Unit,
    onEditBonus: () -> Unit,
    onEditAdvance: () -> Unit,
    onEditOtRate: () -> Unit,
    onEditAbsentDeduction: () -> Unit = {},
    onToggleNightBill: () -> Unit,
    onToggleNastaBill: () -> Unit = {},
    onToggleExcludeAdvance: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // One unified Card representing standard list of all key details
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 1. Salary (single tap)
                if (displayFieldSettings.showSalary) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFE3F2FD))
                            .clickable(onClick = onEditSalary)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("salary_row_salary")
                    ) {
                        SalaryWidgetRow(
                            label = "Salary",
                            value = String.format(Locale.US, "৳ %.0f", settings.salary)
                        )
                    }
                }

                // 2. OT Rate (single tap -> Auto/Custom + Editable Formula)
                if (displayFieldSettings.showOtRate) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFF3E5F5))
                            .clickable(onClick = onEditOtRate)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("salary_row_ot_rate")
                    ) {
                        SalaryWidgetRow(
                            label = "OT Rate",
                            value = String.format(Locale.US, "৳ %.2f", calculations.rate),
                            indicatorText = if (settings.useAutomatedOtRate) "(Auto)" else "(Custom)",
                            indicatorColor = if (settings.useAutomatedOtRate) Color(0xFF0F766E) else Color(0xFF7B1FA2),
                            fontSizeIndicator = 10.sp
                        )
                    }
                }

                // 3. Attendance Bonus (single tap)
                if (displayFieldSettings.showBonus) {
                    val finalBonus = if (calculations.absentCount > 0) 0.0 else settings.bonus
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFE8F5E9))
                            .clickable(onClick = onEditBonus)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("salary_row_bonus")
                    ) {
                        SalaryWidgetRow(
                            label = "Attendance Bonus",
                            value = String.format(Locale.US, "৳ %.0f", finalBonus)
                        )
                    }
                }

                // 4. Absent Deduction (single tap -> Auto/Custom per-day switch + count in brackets)
                if (displayFieldSettings.showAbsentDeduction) {
                    val modeTag = if (settings.useAutomatedAbsentDeduction) "Auto" else "Custom"
                    val perDayDeductionText = if (calculations.perDayDeduction > 0.0) {
                        "($modeTag: ${formatCompactAmount(calculations.perDayDeduction)})"
                    } else {
                        "($modeTag)"
                    }
                    val absentDeductionFormattedValue = buildAnnotatedString {
                        append(String.format(Locale.US, "৳ %.0f", calculations.absentDeduction))
                        append(" ")
                        withStyle(style = SpanStyle(fontSize = 10.sp, fontWeight = FontWeight.Normal, color = Color.Red)) {
                            append(String.format(Locale.US, "(%d)", calculations.absentCount))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFFFEBEE))
                            .clickable(onClick = onEditAbsentDeduction)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("salary_row_absent_deduction")
                    ) {
                        SalaryWidgetRow(
                            label = "Absent",
                            value = absentDeductionFormattedValue,
                            indicatorText = perDayDeductionText,
                            indicatorColor = Color.Red,
                            fontSizeIndicator = 10.sp
                        )
                    }
                }

                // 5. Advance (single tap)
                if (displayFieldSettings.showAdvance) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFFFFDE7))
                            .clickable(onClick = onEditAdvance)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("salary_row_advance")
                    ) {
                        SalaryWidgetRow(
                            label = "Advance",
                            value = String.format(Locale.US, "৳ %.0f", settings.advance)
                        )
                    }
                }

                // 6. OT Salary (GOT)
                if (displayFieldSettings.showOtSalary) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFE0F2F1), shape = RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        SalaryWidgetRow(
                            label = "OT Salary (GOT)",
                            value = String.format(Locale.US, "৳ %.0f", calculations.otSalary)
                        )
                    }
                }

                // 7. Night Bill (shown when Customize Night bill is enabled in OT list)
                if (settings.customizeNightBill) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFFFF3E0), shape = RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        SalaryWidgetRow(
                            label = "Night Bill",
                            value = String.format(Locale.US, "৳ %.0f", calculations.nightBill)
                        )
                    }
                }

                // 8. Others Bill (shown when Others bill option is enabled in Settings)
                if (settings.customizeNastaBill) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFE0F7FA), shape = RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("salary_row_nasta_bill")
                    ) {
                        SalaryWidgetRow(
                            label = "Others Bill",
                            value = String.format(Locale.US, "৳ %.0f", calculations.nastaBill)
                        )
                    }
                }
            }
        }

        // Side-by-side Row containing Payslip and Extra Salary:
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val payslipBrush = Brush.linearGradient(
                colors = listOf(Color(0xFF2980B9), Color(0xFF3498DB))
            )
            val extraBrush = Brush.linearGradient(
                colors = listOf(Color(0xFF8E44AD), Color(0xFF9B59B6))
            )

            // Card 1: Payslip
            Card(
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .background(payslipBrush)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Payslip",
                        color = Color.White.copy(alpha = 0.9f),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.Start)
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = String.format(Locale.US, "৳ %,.0f", calculations.payslip),
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            }

            // Card 2: Extra Salary (EOT + Night Bill)
            Card(
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .background(extraBrush)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Extra Salary",
                        color = Color.White.copy(alpha = 0.9f),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.Start)
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = String.format(Locale.US, "৳ %,.0f", calculations.extraSalary),
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            }
        }

        // Highlight Final Salary Box (HTML: finalSalary linear gradient look)
        val finalBrush = Brush.linearGradient(
            colors = listOf(Color(0xFF22C55E), Color(0xFF16A34A))
        )
        val hasButtons = (settings.advance > 0.0) || (calculations.nightBill > 0.0) || (calculations.nastaBill > 0.0)
        val pillShape = RoundedCornerShape(5.dp)
        val activePillBg = Color(0xFFD1FAE5)
        val activePillBorder = Color(0xFFA7F3D0)
        val activePillContent = Color(0xFF065F46)
        val inactivePillBg = Color(0xFF064E3B).copy(alpha = 0.28f)
        val inactivePillBorder = Color.White.copy(alpha = 0.35f)
        val inactivePillContent = Color.White.copy(alpha = 0.85f)

        Card(
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
        ) {
            Column(
                modifier = Modifier
                    .background(finalBrush)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "Final Salary",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.align(Alignment.Start)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (hasButtons) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (settings.advance > 0.0) {
                                val isAdvActive = !excludeAdvance
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier
                                        .clip(pillShape)
                                        .background(if (isAdvActive) activePillBg else inactivePillBg)
                                        .border(
                                            0.8.dp,
                                            if (isAdvActive) activePillBorder else inactivePillBorder,
                                            pillShape
                                        )
                                        .clickable { onToggleExcludeAdvance() }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("toggle_advance_button")
                                ) {
                                    if (isAdvActive) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Advance included",
                                            tint = activePillContent,
                                            modifier = Modifier.size(10.dp)
                                        )
                                    }
                                    Text(
                                        text = "adv",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        color = if (isAdvActive) activePillContent else inactivePillContent,
                                        maxLines = 1
                                    )
                                }
                            }

                            if (calculations.nightBill > 0.0) {
                                val isNightActive = includeNightBill
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier
                                        .clip(pillShape)
                                        .background(if (isNightActive) activePillBg else inactivePillBg)
                                        .border(
                                            0.8.dp,
                                            if (isNightActive) activePillBorder else inactivePillBorder,
                                            pillShape
                                        )
                                        .clickable { onToggleNightBill() }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("toggle_night_bill_button")
                                ) {
                                    if (isNightActive) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Night bill included",
                                            tint = activePillContent,
                                            modifier = Modifier.size(10.dp)
                                        )
                                    }
                                    Text(
                                        text = "night",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        color = if (isNightActive) activePillContent else inactivePillContent,
                                        maxLines = 1
                                    )
                                }
                            }

                            if (calculations.nastaBill > 0.0) {
                                val isNastaActive = includeNastaBill
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier
                                        .clip(pillShape)
                                        .background(if (isNastaActive) activePillBg else inactivePillBg)
                                        .border(
                                            0.8.dp,
                                            if (isNastaActive) activePillBorder else inactivePillBorder,
                                            pillShape
                                        )
                                        .clickable { onToggleNastaBill() }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("toggle_nasta_bill_button")
                                ) {
                                    if (isNastaActive) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Others bill included",
                                            tint = activePillContent,
                                            modifier = Modifier.size(10.dp)
                                        )
                                    }
                                    Text(
                                        text = "others",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        color = if (isNastaActive) activePillContent else inactivePillContent,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Text(
                        text = String.format(Locale.US, "৳ %,.0f", calculations.finalSalary),
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

// Stylized rows for salary overview
@Composable
fun SalaryWidgetRow(
    label: String,
    value: Any,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null,
    indicatorText: String? = null,
    indicatorColor: Color = Color.Unspecified,
    isBold: Boolean = false,
    fontSizeLabel: TextUnit = 14.sp,
    fontSizeValue: TextUnit = 15.sp,
    fontSizeIndicator: TextUnit = 12.sp
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = label,
                fontSize = fontSizeLabel,
                color = Color(0xFF555555),
                fontWeight = if (isBold) FontWeight.Bold else FontWeight.Medium
            )

            if (!indicatorText.isNullOrEmpty()) {
                Text(
                    text = indicatorText,
                    fontSize = fontSizeIndicator,
                    fontWeight = FontWeight.Bold,
                    color = indicatorColor
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (value) {
                is AnnotatedString -> {
                    Text(
                        text = value,
                        fontSize = fontSizeValue,
                        fontWeight = if (isBold) FontWeight.ExtraBold else FontWeight.Bold,
                        color = if (isBold) Color.Black else Color(0xFF333333)
                    )
                }
                is String -> {
                    Text(
                        text = value,
                        fontSize = fontSizeValue,
                        fontWeight = if (isBold) FontWeight.ExtraBold else FontWeight.Bold,
                        color = if (isBold) Color.Black else Color(0xFF333333)
                    )
                }
                else -> {
                    Text(
                        text = value.toString(),
                        fontSize = fontSizeValue,
                        fontWeight = if (isBold) FontWeight.ExtraBold else FontWeight.Bold,
                        color = if (isBold) Color.Black else Color(0xFF333333)
                    )
                }
            }

            if (actionText != null) {
                if (onActionClick != null) {
                    Text(
                        text = actionText,
                        fontSize = 13.sp,
                        color = Color(0xFF667EEA),
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clickable { onActionClick() }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                } else {
                    Text(
                        text = actionText,
                        fontSize = 12.sp,
                        color = Color(0xFF666666),
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
    HorizontalDivider(color = Color(0xFFECEFF1))
}

// Native alert input helper prompt
@Composable
fun EditValueDialog(
    title: String,
    prompt: String,
    initialValue: Double,
    allowDecimals: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val initStr = remember(initialValue, allowDecimals) {
        if (initialValue > 0.0) {
            if (allowDecimals && initialValue % 1.0 != 0.0) {
                initialValue.toString()
            } else {
                initialValue.toInt().toString()
            }
        } else {
            "0"
        }
    }
    var tfv by remember(initialValue) {
        mutableStateOf(TextFieldValue(text = initStr, selection = TextRange(0, initStr.length)))
    }
    val dismissWithKeyboard = {
        keyboardController?.hide()
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = dismissWithKeyboard,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(prompt, fontSize = 14.sp, color = Color.Gray)
                OutlinedTextField(
                    value = tfv,
                    onValueChange = { newTfv ->
                        val cleanText = newTfv.text.filter { it.isDigit() || (allowDecimals && it == '.') }
                        val validDotCount = if (allowDecimals) cleanText.count { it == '.' } <= 1 else true
                        if (validDotCount && cleanText.length <= 8) {
                            tfv = if (cleanText == newTfv.text) newTfv else newTfv.copy(text = cleanText, selection = TextRange(cleanText.length))
                        }
                    },
                    trailingIcon = {
                        if (tfv.text.isNotEmpty()) {
                            IconButton(onClick = { tfv = TextFieldValue("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear", tint = Color.Gray, modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (allowDecimals) KeyboardType.Decimal else KeyboardType.Number
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    keyboardController?.hide()
                    val num = tfv.text.toDoubleOrNull() ?: 0.0
                    onSave(num)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E))
            ) {
                Text("OK", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = dismissWithKeyboard) {
                Text("Cancel")
            }
        }
    )
}

fun formatCompactAmount(value: Double): String {
    return when {
        value % 1.0 == 0.0 -> value.toInt().toString()
        (value * 10.0) % 1.0 == 0.0 -> String.format(Locale.US, "%.1f", value)
        else -> String.format(Locale.US, "%.2f", value)
    }
}

@Composable
fun EditSalaryAndBasicDialog(
    initialSalary: Double,
    initialBasic: Double,
    onDismiss: () -> Unit,
    onSave: (Double, Double) -> Unit
) {
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val initSalaryStr = remember(initialSalary) {
        if (initialSalary > 0.0) formatCompactAmount(initialSalary) else "0"
    }
    val initBasicStr = remember(initialBasic) {
        if (initialBasic > 0.0) formatCompactAmount(initialBasic) else "0"
    }
    var salaryTfv by remember(initialSalary) {
        mutableStateOf(TextFieldValue(text = initSalaryStr, selection = TextRange(0, initSalaryStr.length)))
    }
    var basicTfv by remember(initialBasic) {
        mutableStateOf(TextFieldValue(text = initBasicStr, selection = TextRange(0, initBasicStr.length)))
    }
    val dismissWithKeyboard = {
        keyboardController?.hide()
        onDismiss()
    }
    val previewBasic = (basicTfv.text.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    AlertDialog(
        onDismissRequest = dismissWithKeyboard,
        title = { Text("Salary ও Basic Edit", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Salary লিখলে Basic স্বয়ংক্রিয়ভাবে পূরণ হবে: (Salary - 3230) / 1.5। প্রয়োজনে Basic আলাদাভাবে এডিট করতে পারবেন।",
                    fontSize = 12.sp,
                    color = Color.Gray
                )
                OutlinedTextField(
                    value = salaryTfv,
                    onValueChange = { newTfv ->
                        val cleanText = newTfv.text.filter { it.isDigit() || it == '.' }
                        if (cleanText.count { it == '.' } <= 1 && cleanText.length <= 9) {
                            val updatedSalary = if (cleanText == newTfv.text) newTfv else newTfv.copy(text = cleanText, selection = TextRange(cleanText.length))
                            if (cleanText != salaryTfv.text) {
                                val autoBasicText = if (cleanText.isEmpty()) {
                                    ""
                                } else {
                                    val sal = cleanText.toDoubleOrNull() ?: 0.0
                                    formatCompactAmount(com.example.util.FormulaEvaluator.calculateBasicFromSalary(sal))
                                }
                                basicTfv = TextFieldValue(
                                    text = autoBasicText,
                                    selection = TextRange(autoBasicText.length)
                                )
                            }
                            salaryTfv = updatedSalary
                        }
                    },
                    label = { Text("Salary (৳)") },
                    trailingIcon = {
                        if (salaryTfv.text.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    salaryTfv = TextFieldValue("")
                                    basicTfv = TextFieldValue("")
                                }
                            ) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear Salary", tint = Color.Gray, modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("salary_input")
                )
                OutlinedTextField(
                    value = basicTfv,
                    onValueChange = { newTfv ->
                        val cleanText = newTfv.text.filter { it.isDigit() || it == '.' }
                        if (cleanText.count { it == '.' } <= 1 && cleanText.length <= 9) {
                            basicTfv = if (cleanText == newTfv.text) newTfv else newTfv.copy(text = cleanText, selection = TextRange(cleanText.length))
                        }
                    },
                    label = { Text("Basic (৳)") },
                    trailingIcon = {
                        if (basicTfv.text.isNotEmpty()) {
                            IconButton(onClick = { basicTfv = TextFieldValue("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear Basic", tint = Color.Gray, modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("basic_input")
                )
                if (previewBasic > 0.0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFE0F2F1),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = String.format(Locale.US, "Auto OT Rate (Basic/104): ৳ %.2f", previewBasic / 104.0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF0F766E)
                            )
                            Text(
                                text = String.format(Locale.US, "Auto Absent/day (Basic/30): ৳ %.2f", previewBasic / 30.0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF0F766E)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    keyboardController?.hide()
                    val sal = (salaryTfv.text.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                    val bas = (basicTfv.text.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                    onSave(sal, bas)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E)),
                modifier = Modifier.testTag("salary_basic_save_button")
            ) {
                Text("OK", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = dismissWithKeyboard) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun EditOtRateDialog(
    settings: UserMonthSettings,
    onDismiss: () -> Unit,
    onSave: (useAutomated: Boolean, customRate: Double, formula: String) -> Unit
) {
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var useAuto by remember(settings.useAutomatedOtRate) { mutableStateOf(settings.useAutomatedOtRate) }
    var formulaText by remember(settings.otRateFormula) {
        mutableStateOf(settings.otRateFormula.ifBlank { UserMonthSettings.DEFAULT_OT_RATE_FORMULA })
    }
    val initCustomStr = remember(settings.customOtRate) {
        if (settings.customOtRate > 0.0) formatCompactAmount(settings.customOtRate) else "0"
    }
    var customRateTfv by remember(initCustomStr) {
        mutableStateOf(TextFieldValue(text = initCustomStr, selection = TextRange(0, initCustomStr.length)))
    }
    val evalResult = remember(formulaText, settings.salary, settings.basic) {
        com.example.util.FormulaEvaluator.evaluateWithStatus(
            formula = formulaText,
            salary = settings.salary,
            basic = settings.basic
        )
    }
    val dismissWithKeyboard = {
        keyboardController?.hide()
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = dismissWithKeyboard,
        title = { Text("OT Rate Settings", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModeSwitchPill(
                        label = "Auto",
                        selected = useAuto,
                        onClick = { useAuto = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ot_rate_mode_auto")
                    )
                    ModeSwitchPill(
                        label = "Custom",
                        selected = !useAuto,
                        onClick = { useAuto = false },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ot_rate_mode_custom")
                    )
                }

                if (useAuto) {
                    Text(
                        text = "স্বয়ংক্রিয় সূত্র লিখুন বা এডিট করুন (যেমন: Basic / 104 বা (Salary - 2450) / 156):",
                        fontSize = 11.5.sp,
                        color = Color(0xFF475569)
                    )
                    OutlinedTextField(
                        value = formulaText,
                        onValueChange = { formulaText = it },
                        label = { Text("OT Rate সূত্র (Formula)") },
                        placeholder = { Text(UserMonthSettings.DEFAULT_OT_RATE_FORMULA) },
                        singleLine = true,
                        isError = !evalResult.isValid,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ot_rate_formula_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Basic: ৳ ${formatCompactAmount(settings.basic)} | Salary: ৳ ${formatCompactAmount(settings.salary)}",
                            fontSize = 10.5.sp,
                            color = Color(0xFF64748B)
                        )
                        if (formulaText.trim() != UserMonthSettings.DEFAULT_OT_RATE_FORMULA) {
                            Text(
                                text = "ডিফল্ট Basic/104",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF16A085),
                                modifier = Modifier
                                    .clickable { formulaText = UserMonthSettings.DEFAULT_OT_RATE_FORMULA }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (evalResult.isValid) Color(0xFFE0F2F1) else Color(0xFFFFEBEE),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (evalResult.isValid) {
                                String.format(Locale.US, "হিসাবকৃত OT Rate: ৳ %.2f / ঘন্টা", evalResult.rate)
                            } else {
                                evalResult.errorMessage ?: "সঠিক সূত্র দিন"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (evalResult.isValid) Color(0xFF065F46) else Color(0xFFC0392B),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                } else {
                    Text(
                        text = "ম্যানুয়াল OT Rate (৳ / ঘন্টা) লিখুন:",
                        fontSize = 12.sp,
                        color = Color(0xFF475569)
                    )
                    OutlinedTextField(
                        value = customRateTfv,
                        onValueChange = { newTfv ->
                            val cleanText = newTfv.text.filter { it.isDigit() || it == '.' }
                            if (cleanText.count { it == '.' } <= 1 && cleanText.length <= 8) {
                                customRateTfv = if (cleanText == newTfv.text) newTfv else newTfv.copy(text = cleanText, selection = TextRange(cleanText.length))
                            }
                        },
                        label = { Text("Custom OT Rate (৳)") },
                        trailingIcon = {
                            if (customRateTfv.text.isNotEmpty()) {
                                IconButton(onClick = { customRateTfv = TextFieldValue("") }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear", tint = Color.Gray, modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ot_rate_custom_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (useAuto && !evalResult.isValid) {
                        return@Button
                    }
                    keyboardController?.hide()
                    val customVal = (customRateTfv.text.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                    val cleanFormula = formulaText.trim().ifBlank { UserMonthSettings.DEFAULT_OT_RATE_FORMULA }
                    onSave(useAuto, customVal, cleanFormula)
                },
                enabled = !useAuto || evalResult.isValid,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E)),
                modifier = Modifier.testTag("ot_rate_save_button")
            ) {
                Text("OK", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = dismissWithKeyboard) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun EditAbsentDeductionDialog(
    settings: UserMonthSettings,
    absentCount: Int,
    onDismiss: () -> Unit,
    onSave: (useAutomated: Boolean, customPerDay: Double) -> Unit
) {
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var useAuto by remember(settings.useAutomatedAbsentDeduction) {
        mutableStateOf(settings.useAutomatedAbsentDeduction)
    }
    val initCustomStr = remember(settings.customPerDayDeduction) {
        if (settings.customPerDayDeduction > 0.0) formatCompactAmount(settings.customPerDayDeduction) else "0"
    }
    var customPerDayTfv by remember(initCustomStr) {
        mutableStateOf(TextFieldValue(text = initCustomStr, selection = TextRange(0, initCustomStr.length)))
    }
    val autoPerDay = remember(settings.basic) {
        if (settings.basic > 0.0) {
            try {
                String.format(Locale.US, "%.2f", settings.basic / 30.0).toDouble()
            } catch (e: Exception) {
                settings.basic / 30.0
            }
        } else 0.0
    }
    val customPerDayVal = (customPerDayTfv.text.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val effectivePerDay = if (useAuto) autoPerDay else customPerDayVal
    val dismissWithKeyboard = {
        keyboardController?.hide()
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = dismissWithKeyboard,
        title = { Text("Absent (Per Day)", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModeSwitchPill(
                        label = "Auto (Basic/30)",
                        selected = useAuto,
                        onClick = { useAuto = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("absent_mode_auto")
                    )
                    ModeSwitchPill(
                        label = "Custom",
                        selected = !useAuto,
                        onClick = { useAuto = false },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("absent_mode_custom")
                    )
                }

                if (useAuto) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFE0F2F1),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "স্বয়ংক্রিয় সূত্র: Basic / 30",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF065F46)
                            )
                            Text(
                                text = "বর্তমান Basic: ৳ ${formatCompactAmount(settings.basic)}",
                                fontSize = 11.5.sp,
                                color = Color(0xFF0F766E)
                            )
                            Text(
                                text = String.format(Locale.US, "প্রতিদিনের কর্তন: ৳ %.2f", autoPerDay),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF065F46)
                            )
                        }
                    }
                } else {
                    Text(
                        text = "প্রতিদিনের অনুপস্থিত কর্তন (Per Day ৳) লিখুন:",
                        fontSize = 12.sp,
                        color = Color(0xFF475569)
                    )
                    OutlinedTextField(
                        value = customPerDayTfv,
                        onValueChange = { newTfv ->
                            val cleanText = newTfv.text.filter { it.isDigit() || it == '.' }
                            if (cleanText.count { it == '.' } <= 1 && cleanText.length <= 8) {
                                customPerDayTfv = if (cleanText == newTfv.text) newTfv else newTfv.copy(text = cleanText, selection = TextRange(cleanText.length))
                            }
                        },
                        label = { Text("Per Day Deduction (৳)") },
                        trailingIcon = {
                            if (customPerDayTfv.text.isNotEmpty()) {
                                IconButton(onClick = { customPerDayTfv = TextFieldValue("") }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear", tint = Color.Gray, modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("absent_custom_per_day_input")
                    )
                }

                Text(
                    text = String.format(
                        Locale.US,
                        "মোট কর্তন (%d দিন): ৳ %.0f",
                        absentCount,
                        effectivePerDay * absentCount
                    ),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFC0392B)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    keyboardController?.hide()
                    onSave(useAuto, customPerDayVal)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E)),
                modifier = Modifier.testTag("absent_save_button")
            ) {
                Text("OK", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = dismissWithKeyboard) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ModeSwitchPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) Color(0xFF16A085) else Color(0xFFF1F5F9),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) Color(0xFF16A085) else Color(0xFFCBD5E1)
        ),
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) Color.White else Color(0xFF334155),
                maxLines = 1
            )
        }
    }
}

// Native dialog editor for detailed day edit
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditOTEntryDialog(
    day: MonthDay,
    entry: OTEntry,
    hasExistingEntry: Boolean,
    customizeNightBill: Boolean = false,
    customizeNastaBill: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (OTEntry, Boolean) -> Unit
) {
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val initialText = remember(day.dateString, entry.otHour, entry.isAbsent, entry.isHoliday, hasExistingEntry) {
        when {
            entry.isAbsent -> "000"
            entry.isHoliday -> "0000"
            hasExistingEntry -> {
                val isNegZero = java.lang.Double.compare(entry.otHour, -0.0) == 0
                when {
                    isNegZero -> "-0"
                    entry.otHour == 0.0 -> "0"
                    entry.otHour % 1.0 == 0.0 -> entry.otHour.toInt().toString()
                    else -> entry.otHour.toString()
                }
            }
            else -> ""
        }
    }
    var tfv by remember(day.dateString, initialText) {
        mutableStateOf(TextFieldValue(text = initialText, selection = TextRange(0, initialText.length)))
    }
    var noteText by remember(day.dateString, entry.notes) {
        mutableStateOf(entry.notes)
    }
    val initialNightBillText = remember(day.dateString, entry.nightBill, hasExistingEntry) {
        if (hasExistingEntry && entry.nightBill > 0.0) {
            formatHours(entry.nightBill)
        } else {
            ""
        }
    }
    var nightBillTfv by remember(day.dateString, initialNightBillText) {
        mutableStateOf(TextFieldValue(text = initialNightBillText, selection = TextRange(0, initialNightBillText.length)))
    }
    val initialNastaBillText = remember(day.dateString, entry.nastaBill, hasExistingEntry) {
        if (hasExistingEntry && entry.nastaBill > 0.0) {
            formatHours(entry.nastaBill)
        } else {
            ""
        }
    }
    var nastaBillTfv by remember(day.dateString, initialNastaBillText) {
        mutableStateOf(TextFieldValue(text = initialNastaBillText, selection = TextRange(0, initialNastaBillText.length)))
    }
    val scrollState = rememberScrollState()
    val scrimInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    val dismissWithKeyboard = {
        keyboardController?.hide()
        onDismiss()
    }

    Dialog(
        onDismissRequest = dismissWithKeyboard,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .clickable(
                    interactionSource = scrimInteraction,
                    indication = null,
                    onClick = dismissWithKeyboard
                )
                .padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .heightIn(max = 580.dp)
                    .clickable(
                        interactionSource = cardInteraction,
                        indication = null,
                        onClick = {}
                    ),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    // Pinned Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            val parts = day.dateString.split("-")
                            val monthVal = parts.getOrNull(1)?.toIntOrNull() ?: 1
                            Text(
                                text = "${day.dayOfMonth} ${DateUtils.getEnglishMonthName(monthVal)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF16A085)
                            )
                            Text(
                                text = day.dayNameBengali,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Gray
                            )
                        }
                        IconButton(onClick = dismissWithKeyboard) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))

                    // Scrollable Body
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(scrollState)
                            .testTag("ot_dialog_scroll_body"),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "💡 টিপ:  000= অনুপস্থিত। 0000=ছুটির দিন",
                            fontSize = 11.sp,
                            color = Color(0xFF555555),
                            fontWeight = FontWeight.Medium
                        )

                        OutlinedTextField(
                            value = tfv,
                            onValueChange = { newTfv ->
                                val cleanText = newTfv.text.filter { it.isDigit() || it == '.' || it == '-' }
                                if (cleanText.length <= 5) {
                                    tfv = if (cleanText == newTfv.text) {
                                        newTfv
                                    } else {
                                        newTfv.copy(text = cleanText, selection = TextRange(cleanText.length))
                                    }
                                }
                            },
                            label = { Text("Edit OT Hours") },
                            placeholder = { Text("OT Hours") },
                            trailingIcon = {
                                if (tfv.text.isNotEmpty()) {
                                    IconButton(onClick = { tfv = TextFieldValue("") }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear", tint = Color.Gray, modifier = Modifier.size(18.dp))
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color(0xFF1A1A1A),
                                unfocusedTextColor = Color(0xFF1A1A1A),
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color.White,
                                cursorColor = Color(0xFF16A085),
                                focusedLabelColor = Color(0xFF16A085),
                                unfocusedLabelColor = Color(0xFF555555),
                                focusedBorderColor = Color(0xFF16A085),
                                unfocusedBorderColor = Color(0xFFBDBDBD)
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp)
                        )

                        // Quick Overtime Response Hours + Absent & Holiday buttons
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "দ্রুত ওটি ঘন্টা (Quick Response)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF0F766E)
                            )

                            val quickOtOptions = listOf("0", "2", "3", "5", "8")
                            val currentTrimmedOt = tfv.text.trim()
                            val currentNumericOt = currentTrimmedOt.toDoubleOrNull()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                quickOtOptions.forEach { valueStr ->
                                    val isSelected = currentTrimmedOt != "000" &&
                                        currentTrimmedOt != "0000" &&
                                        currentNumericOt != null &&
                                        kotlin.math.abs(currentNumericOt - valueStr.toDouble()) < 0.0001 &&
                                        java.lang.Double.compare(currentNumericOt, -0.0) != 0
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSelected) Color(0xFF16A085) else Color(0xFFF0FAF8),
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = if (isSelected) Color(0xFF16A085) else Color(0xFF16A085).copy(alpha = 0.35f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                tfv = TextFieldValue(
                                                    text = valueStr,
                                                    selection = TextRange(valueStr.length)
                                                )
                                            }
                                            .testTag("ot_quick_chip_$valueStr")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = valueStr,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) Color.White else Color(0xFF0F766E)
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Absent chip (000)
                                val isAbsentSelected = tfv.text.trim() == "000"
                                SuggestionChip(
                                    onClick = {
                                        tfv = TextFieldValue(text = "000", selection = TextRange(0, 3))
                                    },
                                    label = { Text("000 (অনুপস্থিত)", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                    colors = SuggestionChipDefaults.suggestionChipColors(
                                        containerColor = if (isAbsentSelected) Color(0xFFE74C3C) else Color(0xFFFDEDEC),
                                        labelColor = if (isAbsentSelected) Color.White else Color(0xFFC0392B)
                                    ),
                                    border = BorderStroke(0.8.dp, Color(0xFFE74C3C).copy(alpha = 0.5f)),
                                    modifier = Modifier.weight(1f)
                                )

                                // Holiday chip (0000)
                                val isHolidaySelected = tfv.text.trim() == "0000"
                                SuggestionChip(
                                    onClick = {
                                        tfv = TextFieldValue(text = "0000", selection = TextRange(0, 4))
                                    },
                                    label = { Text("0000 (ছুটির দিন)", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                    colors = SuggestionChipDefaults.suggestionChipColors(
                                        containerColor = if (isHolidaySelected) Color(0xFF3498DB) else Color(0xFFEBF5FB),
                                        labelColor = if (isHolidaySelected) Color.White else Color(0xFF2980B9)
                                    ),
                                    border = BorderStroke(0.8.dp, Color(0xFF3498DB).copy(alpha = 0.5f)),
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            val trimmedSelection = tfv.text.trim()
                            if (trimmedSelection == "000" || trimmedSelection == "0000") {
                                OutlinedTextField(
                                    value = noteText,
                                    onValueChange = { noteText = it },
                                    label = {
                                        Text(
                                            if (trimmedSelection == "000") "অনুপস্থিত নোট (ঐচ্ছিক)"
                                            else "ছুটির দিনের নোট (ঐচ্ছিক)"
                                        )
                                    },
                                    placeholder = { Text("নোট") },
                                    trailingIcon = {
                                        if (noteText.isNotEmpty()) {
                                            IconButton(onClick = { noteText = "" }) {
                                                Icon(Icons.Default.Clear, contentDescription = "Clear note", tint = Color.Gray, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    },
                                    maxLines = 2,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color(0xFF1A1A1A),
                                        unfocusedTextColor = Color(0xFF1A1A1A),
                                        focusedContainerColor = Color.White,
                                        unfocusedContainerColor = Color.White,
                                        cursorColor = Color(0xFF16A085),
                                        focusedLabelColor = Color(0xFF16A085),
                                        unfocusedLabelColor = Color(0xFF555555),
                                        focusedBorderColor = Color(0xFF16A085),
                                        unfocusedBorderColor = Color(0xFFBDBDBD),
                                        focusedPlaceholderColor = Color(0xFF757575),
                                        unfocusedPlaceholderColor = Color(0xFF757575)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ot_entry_note_input"),
                                    shape = RoundedCornerShape(8.dp)
                                )
                            } else if (customizeNightBill || customizeNastaBill) {
                                val bothBillInputs = customizeNightBill && customizeNastaBill
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (customizeNightBill) {
                                        OutlinedTextField(
                                            value = nightBillTfv,
                                            onValueChange = { newTfv ->
                                                val clean = newTfv.text.filter { it.isDigit() || it == '.' }
                                                if (clean.count { it == '.' } <= 1 && clean.length <= 7) {
                                                    nightBillTfv = if (clean == newTfv.text) {
                                                        newTfv
                                                    } else {
                                                        newTfv.copy(text = clean, selection = TextRange(clean.length))
                                                    }
                                                }
                                            },
                                            label = {
                                                Text(
                                                    "Night Bill (৳)",
                                                    fontSize = if (bothBillInputs) 11.sp else 13.sp,
                                                    maxLines = 1
                                                )
                                            },
                                            placeholder = {
                                                Text(
                                                    if (bothBillInputs) "100, 200" else "যেমন: 100, 200",
                                                    fontSize = if (bothBillInputs) 12.sp else 14.sp,
                                                    maxLines = 1
                                                )
                                            },
                                            trailingIcon = {
                                                if (nightBillTfv.text.isNotEmpty()) {
                                                    IconButton(onClick = { nightBillTfv = TextFieldValue("") }) {
                                                        Icon(
                                                            Icons.Default.Clear,
                                                            contentDescription = "Clear night bill",
                                                            tint = Color.Gray,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            singleLine = true,
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedTextColor = Color(0xFF1A1A1A),
                                                unfocusedTextColor = Color(0xFF1A1A1A),
                                                focusedContainerColor = Color.White,
                                                unfocusedContainerColor = Color.White,
                                                cursorColor = Color(0xFF16A085),
                                                focusedLabelColor = Color(0xFF16A085),
                                                unfocusedLabelColor = Color(0xFF555555),
                                                focusedBorderColor = Color(0xFF16A085),
                                                unfocusedBorderColor = Color(0xFFBDBDBD),
                                                focusedPlaceholderColor = Color(0xFF757575),
                                                unfocusedPlaceholderColor = Color(0xFF757575)
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("ot_night_bill_input"),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                    }

                                    if (customizeNastaBill) {
                                        OutlinedTextField(
                                            value = nastaBillTfv,
                                            onValueChange = { newTfv ->
                                                val clean = newTfv.text.filter { it.isDigit() || it == '.' }
                                                if (clean.count { it == '.' } <= 1 && clean.length <= 7) {
                                                    nastaBillTfv = if (clean == newTfv.text) {
                                                        newTfv
                                                    } else {
                                                        newTfv.copy(text = clean, selection = TextRange(clean.length))
                                                    }
                                                }
                                            },
                                            label = {
                                                Text(
                                                    "Others Bill (৳)",
                                                    fontSize = if (bothBillInputs) 11.sp else 13.sp,
                                                    maxLines = 1
                                                )
                                            },
                                            placeholder = {
                                                Text(
                                                    if (bothBillInputs) "50, 100" else "যেমন: 50, 100",
                                                    fontSize = if (bothBillInputs) 12.sp else 14.sp,
                                                    maxLines = 1
                                                )
                                            },
                                            trailingIcon = {
                                                if (nastaBillTfv.text.isNotEmpty()) {
                                                    IconButton(onClick = { nastaBillTfv = TextFieldValue("") }) {
                                                        Icon(
                                                            Icons.Default.Clear,
                                                            contentDescription = "Clear others bill",
                                                            tint = Color.Gray,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            singleLine = true,
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedTextColor = Color(0xFF1A1A1A),
                                                unfocusedTextColor = Color(0xFF1A1A1A),
                                                focusedContainerColor = Color.White,
                                                unfocusedContainerColor = Color.White,
                                                cursorColor = Color(0xFF16A085),
                                                focusedLabelColor = Color(0xFF16A085),
                                                unfocusedLabelColor = Color(0xFF555555),
                                                focusedBorderColor = Color(0xFF16A085),
                                                unfocusedBorderColor = Color(0xFFBDBDBD),
                                                focusedPlaceholderColor = Color(0xFF757575),
                                                unfocusedPlaceholderColor = Color(0xFF757575)
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("ot_nasta_bill_input"),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))

                    // Pinned Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = dismissWithKeyboard) {
                            Text("বাতিল")
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Button(
                            onClick = {
                                keyboardController?.hide()
                                val trimmed = tfv.text.trim()
                                var isValid = false
                                var finalHour = 0.0
                                var finalHoliday = false
                                var finalAbsent = false
                                var shouldDelete = false

                                if (trimmed == "000") {
                                    finalAbsent = true
                                    isValid = true
                                } else if (trimmed == "0000") {
                                    finalHoliday = true
                                    isValid = true
                                } else if (trimmed.isEmpty()) {
                                    val enteredNight = nightBillTfv.text.trim().toDoubleOrNull()
                                    val enteredNasta = nastaBillTfv.text.trim().toDoubleOrNull()
                                    val hasNight = customizeNightBill && enteredNight != null && enteredNight > 0.0
                                    val hasNasta = customizeNastaBill && enteredNasta != null && enteredNasta > 0.0
                                    if (hasNight || hasNasta) {
                                        finalHour = 0.0
                                        isValid = true
                                    } else {
                                        shouldDelete = true
                                        isValid = true
                                    }
                                } else {
                                    val num = trimmed.toDoubleOrNull()
                                    if (num != null && num in -24.0..24.0) {
                                        if (num > 0.0 && num < 1.0) {
                                            // invalid positive OT
                                        } else {
                                            finalHour = num
                                            isValid = true
                                        }
                                    }
                                }

                                if (isValid) {
                                    val finalNotes = if (finalAbsent || finalHoliday) noteText.trim() else ""
                                    val finalNightBill = when {
                                        finalAbsent || finalHoliday || shouldDelete -> 0.0
                                        customizeNightBill -> {
                                            nightBillTfv.text.trim().toDoubleOrNull()?.takeIf { it >= 0.0 } ?: 0.0
                                        }
                                        else -> entry.nightBill.coerceAtLeast(0.0)
                                    }
                                    val finalNastaBill = when {
                                        finalAbsent || finalHoliday || shouldDelete -> 0.0
                                        customizeNastaBill -> {
                                            nastaBillTfv.text.trim().toDoubleOrNull()?.takeIf { it >= 0.0 } ?: 0.0
                                        }
                                        else -> entry.nastaBill.coerceAtLeast(0.0)
                                    }
                                    onSave(
                                        entry.copy(
                                            otHour = finalHour,
                                            isHoliday = finalHoliday,
                                            isAbsent = finalAbsent,
                                            notes = finalNotes,
                                            nightBill = finalNightBill,
                                            nastaBill = finalNastaBill
                                        ),
                                        shouldDelete
                                    )
                                } else {
                                    Toast.makeText(context, "সঠিক মান দিন (-২৪ থেকে ২৪, অথবা 000/0000)", Toast.LENGTH_LONG).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A085)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("সংরক্ষণ", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BackupRestoreSection(
    onBackupFile: () -> Unit,
    onRestoreFile: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Sync",
                    tint = Color(0xFF16A085),
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Backup & Restore",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF2C3E50)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onBackupFile,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF16A085)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Backup")
                }
                OutlinedButton(
                    onClick = onRestoreFile,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF16A085)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Restore")
                }
            }
        }
    }
}

fun getAppSigningSignatures(context: android.content.Context): Triple<String, String, String> {
    val packageName = context.packageName
    var sha1 = "Unavailable"
    var sha256 = "Unavailable"
    try {
        val packageInfo = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            context.packageManager.getPackageInfo(
                packageName,
                android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(
                packageName,
                android.content.pm.PackageManager.GET_SIGNATURES
            )
        }

        val signatures = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            packageInfo.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures
        }

        if (signatures != null && signatures.isNotEmpty()) {
            val cert = signatures[0].toByteArray()
            
            // SHA-1
            val mdSha1 = java.security.MessageDigest.getInstance("SHA-1")
            val publicKeySha1 = mdSha1.digest(cert)
            sha1 = publicKeySha1.joinToString(":") { String.format("%02X", it) }

            // SHA-256
            val mdSha256 = java.security.MessageDigest.getInstance("SHA-256")
            val publicKeySha256 = mdSha256.digest(cert)
            sha256 = publicKeySha256.joinToString(":") { String.format("%02X", it) }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return Triple(packageName, sha1, sha256)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UserProfileDialog(
    authUser: AppAuthUser?,
    webClientId: String,
    authErrorMessage: String?,
    customProfileUpdateKey: Long,
    onProfileImageUpdated: () -> Unit,
    onSignInClick: () -> Unit,
    onSimulateSignIn: (String, String) -> Unit,
    onSignOutClick: () -> Unit,
    onClientIdChange: (String) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
    val (appPackage, appSha1, appSha256) = remember(context) { getAppSigningSignatures(context) }
    var expandedConfig by remember { mutableStateOf(false) }
    var tempClientId by remember { mutableStateOf(webClientId) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(onClick = onDismissRequest) {
                Text("বন্ধ করুন", fontWeight = FontWeight.Bold, color = Color(0xFF16A085))
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AccountCircle,
                    contentDescription = "User Profile",
                    tint = Color(0xFF1ABC9C),
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = if (authUser != null) "আপনার প্রোফাইল" else "গুগল অ্যাকাউন্ট সিঙ্ক",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF2C3E50)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (authUser != null) {
                    // Logged In Status Card
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8F9F9)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // User Profile Avatar
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(Color(0xFFE3F2FD))
                                    .border(2.dp, Color(0xFF1ABC9C), androidx.compose.foundation.shape.CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!authUser.photoUrl.isNullOrEmpty()) {
                                    AsyncImage(
                                        model = authUser.photoUrl,
                                        contentDescription = "Google Photo",
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    val initial = if (authUser.displayName.isNotEmpty()) authUser.displayName.take(1).uppercase() else "G"
                                    Text(
                                        text = initial,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 28.sp,
                                        color = Color(0xFF1ABC9C)
                                    )
                                }
                            }

                            // Info labels
                            Text(
                                text = authUser.displayName,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = Color(0xFF2C3E50),
                                textAlign = TextAlign.Center
                            )

                            Text(
                                text = authUser.email.ifEmpty { "no-email@google.com" },
                                fontSize = 12.sp,
                                color = Color(0xFF7F8C8D),
                                textAlign = TextAlign.Center
                            )

                            // Status badge and Sync Row
                            var syncStatus by remember { mutableStateOf("ডাটা ক্লাউড সার্ভারের সাথে সিঙ্ক করতে Sync বাটনে চাপুন।") }
                            var isSyncing by remember { mutableStateOf(false) }

                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = if (authUser.isSimulated) Color(0xFFFFF3E0) else Color(0xFFE8F5E9),
                                    contentColor = if (authUser.isSimulated) Color(0xFFE67E22) else Color(0xFF2E7D32),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(1f).height(38.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Logged",
                                            modifier = Modifier.size(15.dp),
                                            tint = if (authUser.isSimulated) Color(0xFFE67E22) else Color(0xFF22C55E)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (authUser.isSimulated) "সিমুলেশন মোড" else "Google Login (✔)",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        if (!isSyncing) {
                                            isSyncing = true
                                            scope.launch {
                                                com.example.util.FirebaseSyncHelper.syncAll(context, "google_${authUser.uid}") { progress ->
                                                    syncStatus = progress
                                                }
                                                isSyncing = false
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2980B9)),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier.height(38.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (isSyncing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(12.dp),
                                                color = Color.White,
                                                strokeWidth = 1.5.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = "Sync",
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        Text(
                                            text = "Sync",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            Text(
                                text = syncStatus,
                                fontSize = 11.sp,
                                color = Color(0xFF34495E),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                lineHeight = 14.sp
                            )
                        }
                    }

                    Text(
                        text = "আপনার প্রতিটি অ্যাকাউন্টের ডাটা পুরোপুরি আলাদা এবং নিরাপদে ক্লাউডে সিঙ্ক থাকে।",
                        fontSize = 11.sp,
                        color = Color(0xFF7F8C8D)
                    )

                    // Logout Button
                    Button(
                        onClick = {
                            onSignOutClick()
                            onDismissRequest()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE74C3C)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().height(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ExitToApp,
                            contentDescription = "Logout",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Logout",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }

                } else {
                    // Not logged in UI
                    Text(
                        text = "গুগল অ্যাকাউন্ট দিয়ে সিঙ্ক করলে আপনার ডাটা হারিয়ে যাবে না এবং যেকোনো ডিভাইস থেকে অ্যাক্সেস করতে পারবেন।",
                        fontSize = 12.5.sp,
                        color = Color(0xFF5D6D7E),
                        lineHeight = 18.sp
                    )

                    // Local profile card to add custom profile image from gallery
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8F9F9)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val customFile = remember(customProfileUpdateKey) {
                                java.io.File(context.filesDir, "custom_profile.jpg")
                            }
                            val localImageExists = remember(customFile, customProfileUpdateKey) {
                                customFile.exists()
                            }

                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(Color(0xFFE3F2FD))
                                    .border(2.dp, Color(0xFF1ABC9C), androidx.compose.foundation.shape.CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (localImageExists) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(customFile)
                                            .memoryCachePolicy(coil.request.CachePolicy.DISABLED)
                                            .diskCachePolicy(coil.request.CachePolicy.DISABLED)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = "Custom Local Profile Picture",
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = "H",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 28.sp,
                                        color = Color(0xFF1ABC9C)
                                    )
                                }
                            }

                            val galleryLauncher = rememberLauncherForActivityResult(
                                contract = ActivityResultContracts.GetContent()
                            ) { uri ->
                                uri?.let {
                                    try {
                                        val inputStream = context.contentResolver.openInputStream(it)
                                        if (inputStream != null) {
                                            val file = java.io.File(context.filesDir, "custom_profile.jpg")
                                            java.io.FileOutputStream(file).use { output ->
                                                inputStream.use { input ->
                                                    input.copyTo(output)
                                                }
                                            }
                                            onProfileImageUpdated()
                                        }
                                    } catch (e: java.lang.Exception) {
                                        e.printStackTrace()
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    galleryLauncher.launch("image/*")
                                },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1ABC9C)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.height(38.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AccountCircle,
                                        contentDescription = "Add Profile Image",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "গ্যালারি থেকে ছবি যুক্ত করুন",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            if (localImageExists) {
                                TextButton(
                                    onClick = {
                                        try {
                                            val file = java.io.File(context.filesDir, "custom_profile.jpg")
                                            if (file.exists()) {
                                                file.delete()
                                            }
                                            onProfileImageUpdated()
                                        } catch (e: java.lang.Exception) {
                                            e.printStackTrace()
                                        }
                                    }
                                ) {
                                    Text(
                                        text = "ছবিটি মুছে ফেলুন",
                                        color = Color(0xFFE74C3C),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Google Login option
                        Button(
                            onClick = {
                                onSignInClick()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1ABC9C)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().height(45.dp)
                        ) {
                            Text(
                                text = "গুগল দিয়ে লগইন করুন",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Configuration Expandable Trigger
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandedConfig = !expandedConfig }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "এডভান্সড গুগল অথেনটিকেশন সেটিংস",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF34495E)
                    )
                    Icon(
                        imageVector = if (expandedConfig) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = "Expand",
                        tint = Color(0xFF7F8C8D),
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (expandedConfig) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFF8F9F9), shape = RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Firebase Web Client ID (ওয়েব ক্লায়েন্ট আইডি)",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF34495E)
                        )
                        OutlinedTextField(
                            value = tempClientId,
                            onValueChange = { tempClientId = it },
                            placeholder = { Text("Enter Web Client ID for Google Auth", fontSize = 10.sp) },
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            trailingIcon = {
                                IconButton(
                                    onClick = { onClientIdChange(tempClientId) }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Save Client ID",
                                        tint = Color(0xFF27AE60),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        )
                        Text(
                            text = "ফায়ারবেজ গুগল অথেনটিকেশন কানেক্ট করতে আপনার ওয়েব ক্লায়েন্ট আইডি এখানে সেভ করুন।",
                            fontSize = 9.sp,
                            color = Color(0xFF95A5A6)
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = Color(0xFFBDC3C7).copy(alpha = 0.5f),
                            thickness = 0.5.dp
                        )

                        Text(
                            text = "আপনার ফোনের App Signatures (SHA):",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF2C3E50)
                        )

                        Text(
                            text = "গুগল লগইন ফেইল ১০ রোড কোডটি সমাধান করতে আপনার ফায়ারবেস কনসোলে এই প্যাকেজ নাম এবং SHA-১ যোগ করতে হবে।",
                            fontSize = 9.sp,
                            color = Color(0xFF7F8C8D),
                            lineHeight = 12.sp
                        )

                        // Package Name Item
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.White, shape = RoundedCornerShape(6.dp))
                                .border(1.dp, Color(0xFFECF0F1), shape = RoundedCornerShape(6.dp))
                                .padding(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "প্যাকেজ নাম (Package Name):",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF7F8C8D)
                                )
                                Text(
                                    text = "কপি করুন",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1ABC9C),
                                    modifier = Modifier
                                        .clickable {
                                            clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(appPackage))
                                            android.widget.Toast.makeText(context, "প্যাকেজ নাম কপি করা হয়েছে!", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(vertical = 2.dp, horizontal = 4.dp)
                                )
                            }
                            Text(
                                text = appPackage,
                                fontSize = 10.sp,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                color = Color(0xFF34495E)
                            )
                        }

                        // SHA-1 Item
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.White, shape = RoundedCornerShape(6.dp))
                                .border(1.dp, Color(0xFFECF0F1), shape = RoundedCornerShape(6.dp))
                                .padding(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "SHA-১ ফিঙ্গারপ্রিন্ট (SHA-1):",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF7F8C8D)
                                )
                                Text(
                                    text = "কপি করুন",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1ABC9C),
                                    modifier = Modifier
                                        .clickable {
                                            clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(appSha1))
                                            android.widget.Toast.makeText(context, "SHA-১ কপি করা হয়েছে!", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(vertical = 2.dp, horizontal = 4.dp)
                                )
                            }
                            Text(
                                text = appSha1,
                                fontSize = 9.sp,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                color = Color(0xFF34495E),
                                lineHeight = 13.sp
                            )
                        }

                        // SHA-256 Item
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.White, shape = RoundedCornerShape(6.dp))
                                .border(1.dp, Color(0xFFECF0F1), shape = RoundedCornerShape(6.dp))
                                .padding(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "SHA-২৫৬ ফিঙ্গারপ্রিন্ট (SHA-256):",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF7F8C8D)
                                )
                                Text(
                                    text = "কপি করুন",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1ABC9C),
                                    modifier = Modifier
                                        .clickable {
                                            clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(appSha256))
                                            android.widget.Toast.makeText(context, "SHA-২৫৬ কপি করা হয়েছে!", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(vertical = 2.dp, horizontal = 4.dp)
                                )
                            }
                            Text(
                                text = appSha256,
                                fontSize = 9.sp,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                color = Color(0xFF34495E),
                                lineHeight = 13.sp
                            )
                        }
                    }
                }

                if (!authErrorMessage.isNullOrEmpty()) {
                    Text(
                        text = authErrorMessage,
                        color = Color(0xFFC0392B),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                    )
                }
            }
        },
        containerColor = Color.White,
        shape = RoundedCornerShape(16.dp)
    )
}

// Helper to build ImageVector from SVG path string with custom viewport for Font Awesome Brands
fun createFontAwesomeIcon(name: String, svgPath: String, width: Float, height: Float): ImageVector {
    return ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = width,
        viewportHeight = height
    ).addPath(
        pathData = PathParser().parsePathString(svgPath).toNodes(),
        fill = SolidColor(Color.White)
    ).build()
}

val FacebookIcon = createFontAwesomeIcon(
    name = "Facebook",
    svgPath = "M80 299.3V256H124V170c0-44.5 24.4-69 64.9-69 19.4 0 39.8 3.5 39.8 3.5v43.8h-22.5c-22 0-28.9 13.7-28.9 27.7v34h49.3l-7.9 43.3H177.3V448h-53.3V299.3H80z",
    width = 320f,
    height = 512f
)

val WhatsAppIcon = createFontAwesomeIcon(
    name = "WhatsApp",
    svgPath = "M380.9 97.1C339 55.1 283.2 32 223.9 32c-122.4 0-222 99.6-222 222 0 39.1 10.2 77.3 29.6 111L3 480l117.7-30.9c32.4 17.7 68.9 27 106.1 27h.1c122.3 0 224.1-99.6 224.1-222 0-59.3-25.2-115-67.1-117zm-157 341.6c-33.2 0-65.7-8.9-94-25.7l-6.7-4-69.8 18.3L72 359.2l-4.4-7c-18.5-29.4-28.2-63.3-28.2-98.2 0-101.7 82.8-184.5 184.6-184.5 49.3 0 95.6 19.2 130.4 54.1 34.8 34.9 56.2 81.2 56.1 130.5 0 101.8-84.9 184.6-186.6 184.6zm101.2-138.2c-5.5-2.8-32.8-16.2-37.9-18-5.1-1.9-8.8-2.8-12.5 2.8-3.7 5.6-14.3 18-17.6 21.8-3.2 3.7-6.5 4.2-12 1.4-32.6-16.3-54-29.1-75.5-66-5.7-9.8 5.7-9.1 16.3-30.3 1.8-3.7.9-6.9-.5-9.7-1.4-2.8-12.5-30.1-17.1-41.2-4.5-10.8-9.1-9.3-12.5-9.5-3.2-.2-6.9-.2-10.6-.2-3.7 0-9.7 1.4-14.8 6.9-5.1 5.6-19.4 19-19.4 46.3 0 27.3 19.9 53.7 22.6 57.4 2.8 3.7 39.1 59.7 94.8 83.8 35.2 15.2 49 16.5 66.6 13.9 10.7-1.6 32.8-13.4 37.4-26.4 4.6-13 4.6-24.1 3.2-26.4-1.3-2.5-5-3.9-10.5-6.6z",
    width = 448f,
    height = 512f
)

val InstagramIcon = createFontAwesomeIcon(
    name = "Instagram",
    svgPath = "M224.1 141c-63.6 0-114.9 51.3-114.9 114.9s51.3 114.9 114.9 114.9S339 319.5 339 255.9 287.7 141 224.1 141zm0 189.6c-41.1 0-74.7-33.5-74.7-74.7s33.5-74.7 74.7-74.7 74.7 33.5 74.7 74.7-33.6 74.7-74.7 74.7zm146.4-194.3c0 14.9-12 26.8-26.8 26.8-14.9 0-26.8-12-26.8-26.8s12-26.8 26.8-26.8 26.8 12 26.8 26.8zm76.1 27.2c-1.7-35.9-9.9-67.7-36.2-93.9-26.2-26.2-58-34.4-93.9-36.2-37-2.1-147.9-2.1-184.9 0-35.8 1.7-67.6 9.9-93.9 36.1s-34.4 58-36.2 93.9c-2.1 37-2.1 147.9 0 184.9 1.7 35.9 9.9 67.7 36.2 93.9s58 34.4 93.9 36.2c37 2.1 147.9 2.1 184.9 0 35.9-1.7 67.7-9.9 93.9-36.2 26.2-26.2 34.4-58 36.2-93.9 2.1-37 2.1-147.8 0-184.8zM398.8 388c-7.8 19.6-22.9 34.7-42.6 42.6-29.5 11.7-99.5 9-132.1 9s-102.7 2.6-132.1-9c-19.6-7.8-34.7-22.9-42.6-42.6-11.7-29.5-9-99.5-9-132.1s-2.6-102.7 9-132.1c7.8-19.6 22.9-34.7 42.6-42.6 29.5-11.7 99.5-9 132.1-9s102.7-2.6 132.1 9c19.6 7.8 34.7 22.9 42.6 42.6 11.7 29.5 9 99.5 9 132.1s2.7 102.7-9 132.1z",
    width = 448f,
    height = 512f
)

val TelegramIcon = createFontAwesomeIcon(
    name = "Telegram",
    svgPath = "M248 8C111 8 0 119 0 256s111 248 248 248 248-111 248-248S385 8 248 8zm121.8 169.9l-40.7 191.8c-3 13.6-11.1 16.9-22.4 10.5l-62-45.7-29.9 28.8c-3.3 3.3-6.1 6.1-12.5 6.1l4.4-63.1 114.9-103.8c5-4.4-1.1-6.9-7.7-2.5l-142 89.4-61.2-19.1c-13.3-4.2-13.6-13.3 2.8-19.7l239.1-92.2c11.1-4 20.8 2.7 17.2 19.5z",
    width = 496f,
    height = 512f
)

val TwitterXIcon = createFontAwesomeIcon(
    name = "TwitterX",
    svgPath = "M389.2 48h70.6L305.6 224.2 487 464H345L233.7 318.6 106.5 464H35.8L200.7 275.5 26.8 48H172.4L272.9 180.9 389.2 48zM364.4 421.8h39.1L151.1 88h-42L364.4 421.8z",
    width = 512f,
    height = 512f
)

val ThreadsIcon = createFontAwesomeIcon(
    name = "Threads",
    svgPath = "M431.1 230.1c-3.8-33.1-23.9-63-54.1-80.4c-32.9-19-74.3-24.1-113.8-24.1h-4.3c-1.3 0-2.6 0-3.9 .1c-22.6 .8-44.5 5.5-65 13.9l.4-.2C150.7 155.6 120 188.7 120 230c0 15 4.8 28.3 13.5 38.6c11.3 13.4 28.5 21.6 47.9 22.8c1.3 .1 2.6 .1 3.9 .1c23.6 0 46-7.8 63-22c1.4-1.2 1.4-3.3 .1-4.6l-11.1-10.7c-1.2-1.2-3.1-1.2-4.3 0c-12.8 10.4-29.4 16.2-47.5 16.2c-1.1 0-2.2 0-3.3-.1c-13.2-.8-24.4-6.3-31.5-15.5c-5.7-7.4-8.8-16.7-8.8-26.8c0-26.8 18.6-48.5 45.4-56c15.7-4.4 32.4-6.6 49.3-6.6h4.3c33.5 0 68 4.2 95 19.8c22.8 13.1 36.8 34.6 39 59.2c2.5 27.6-7.6 51.5-27.1 63.9c-11.5 7.3-25.2 10.8-39.7 10.1c-14.5-.7-27.4-5.6-35.3-13.4c-10-9.8-14.8-24.3-13.4-40.7c1.7-20.1 11.2-38.6 26.6-51.8C274.5 192.5 291 186 308.2 186c3.4 0 6.9 .3 10.3 .8c12.2 1.9 22.3 8.3 27.8 17.7c4.1 7 5.7 15.3 4.6 23.7c-2 15.6-11.1 29.3-24.8 37.6c-7.2 4.4-15 6.6-22.8 6.6c-1.2 0-2.5 0-3.7-.1c-13.4-.8-24.6-6.4-31.4-15.6c-5.7-7.6-8.7-17-8.7-27.1c0-26.4 18.5-47.7 44.9-55.2c15.4-4.4 31.8-6.6 48.3-6.6h3.4c1.2 0 2.4 0 3.7 .1c23.4 .8 45.7 8.3 64.3 21.6c1.3 .9 3.1 .7 4-.5l10.3-13.6c.9-1.2 .8-2.9-.4-3.8c-21.6-15.4-47.4-24.1-74.5-25c-1.6-.1-3.3-.1-4.9-.1h-3.4c-20.1 0-40 2.6-58.9 7.9c-34.1 9.6-59.9 37.5-64.8 70.3c-1.4 9.1-1.1 18.4 .9 27.4c4 18.1 14.9 33.7 30 43.6c14.2 9.3 31.2 13.9 49.3 13.9c1.6 0 3.3 0 4.9-.1c11.5-.7 22.8-3.7 32.9-8.7c21.8-10.9 36.8-32.3 40.2-57.5c1.8-13.4-.8-26.6-7.3-37.4c-8.8-14.8-24.7-24.8-43.7-27.7c-5.4-.8-10.9-1.2-16.4-1.2c-23.7 0-46.6 8.7-64.6 24.1c-21.7 18.6-35.1 44.8-37.5 73.2c-2.3 26.6 5.5 50.3 21.5 66c13 12.8 31.8 20.3 53 21.1c1.9 .1 3.9 .1 5.8 .1c20.3 0 39.8-5.3 56.5-15.1c29.1-17.1 44.8-50.7 41.2-88.1zm-135 12.8c-1.2 14.5-12 25.4-25.4 25.4c-.9 0-1.9 0-2.8-.1c-13.1-.8-23.3-10.8-23.3-24c0-24.1 16.9-43.5 41-50.4c1.1-.3 2.2-.6 3.3-.9c-.1 4.3-.1 8.7-.1 13v3.7c0 10.4-4.8 23.3-12.7 33.3z",
    width = 448f,
    height = 512f
)

@Composable
fun SocialIconItem(
    name: String,
    bgGradient: Brush,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Card(
        shape = androidx.compose.foundation.shape.CircleShape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .size(40.dp)
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgGradient),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = name,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun DeveloperInfoDialog(onDismissRequest: () -> Unit) {
    val context = LocalContext.current
    var isDevImageError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(onClick = onDismissRequest) {
                Text("বন্ধ করুন", fontWeight = FontWeight.Bold, color = Color(0xFF1ABC9C))
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "App Developer Info",
                    tint = Color(0xFF1ABC9C),
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = "অ্যাপ ডেভেলপার প্রোফাইল",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF2C3E50)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Profile picture
                Box(
                    modifier = Modifier
                        .size(90.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color(0xFFE3F2FD))
                        .border(3.dp, Color(0xFF1ABC9C), androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (!isDevImageError) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data("https://pbs.twimg.com/profile_images/1549038045931769862/NJjQA0_i_400x400.jpg")
                                .crossfade(true)
                                .build(),
                            contentDescription = "Developer Profile Image",
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            onState = { state ->
                                if (state is coil.compose.AsyncImagePainter.State.Error) {
                                    isDevImageError = true
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = "H",
                            fontWeight = FontWeight.Bold,
                            fontSize = 36.sp,
                            color = Color(0xFF1ABC9C)
                        )
                    }
                }

                // Developer Name & Description
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Hridoy Hasan Yeasin",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF2C3E50)
                    )
                    Text(
                        text = "Lead Android Developer",
                        fontSize = 12.sp,
                        color = Color(0xFF1ABC9C),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                        fontSize = 10.5.sp,
                        color = Color(0xFF64748B),
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "আপনার প্রতিদিনের ওভারটাইম কার্যঘণ্টা, মাসিক বেতন, অতিরিক্ত কাজের বিবরণ ও বোনাসের হিসাব সহজে ও নির্ভুলভাবে সংরক্ষণ করার জন্য ডিজাইনকৃত চমৎকার ট্র্যাকার অ্যাপ।",
                        fontSize = 11.5.sp,
                        color = Color(0xFF7F8C8D),
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = Color(0xFFECF0F1))

                // Beautiful professional Contact Card (Phone & Email)
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF8F9F9)),
                    border = BorderStroke(0.8.dp, Color(0xFFBDC3C7).copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Phone Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    try {
                                        val intent = Intent(Intent.ACTION_DIAL).apply {
                                            data = Uri.parse("tel:01600180139")
                                        }
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        android.widget.Toast.makeText(context, "ডায়ালার অ্যাপ্লিকেশন পাওয়া যায়নি", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFFE8F8F5)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Phone,
                                    contentDescription = "Phone Link",
                                    tint = Color(0xFF1ABC9C),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "মোবাইল নম্বর",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF7F8C8D)
                                )
                                Text(
                                    text = "01600180139",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF2C3E50)
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = "Dial",
                                tint = Color(0xFF1ABC9C),
                                modifier = Modifier.size(14.dp)
                            )
                        }

                        HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFBDC3C7).copy(alpha = 0.3f))

                        // Email Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    try {
                                        val intent = Intent(Intent.ACTION_SENDTO).apply {
                                            data = Uri.parse("mailto:hridoyeasin63@gmail.com")
                                        }
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        android.widget.Toast.makeText(context, "ইমেইল অ্যাপ্লিকেশন পাওয়া যায়নি", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFFE8F8F5)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Email,
                                    contentDescription = "Email Link",
                                    tint = Color(0xFF1ABC9C),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "ইমেইল এড্রেস",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF7F8C8D)
                                )
                                Text(
                                    text = "hridoyeasin63@gmail.com",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF2C3E50)
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.Send,
                                contentDescription = "Email Send",
                                tint = Color(0xFF1ABC9C),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = Color(0xFFECF0F1))

                // Social Grid Title
                Text(
                    text = "সোশ্যাল কানেকশন (Social Media)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF7F8C8D),
                    modifier = Modifier.align(Alignment.Start)
                )

                // Compact Social Icons Row (Single line of 6 icons)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SocialIconItem(
                        name = "Facebook",
                        bgGradient = Brush.verticalGradient(listOf(Color(0xFF1877F2), Color(0xFF0D56B7))),
                        icon = FacebookIcon,
                        onClick = { openUrl(context, "https://www.facebook.com/hridoyeasin63") }
                    )
                    SocialIconItem(
                        name = "WhatsApp",
                        bgGradient = Brush.verticalGradient(listOf(Color(0xFF25D366), Color(0xFF128C7E))),
                        icon = WhatsAppIcon,
                        onClick = { openUrl(context, "https://wa.me/8801600180139") }
                    )
                    SocialIconItem(
                        name = "Instagram",
                        bgGradient = Brush.verticalGradient(listOf(Color(0xFFF09433), Color(0xFFE1306C), Color(0xFFBC1888))),
                        icon = InstagramIcon,
                        onClick = { openUrl(context, "https://www.instagram.com/hridoyhasan6304") }
                    )
                    SocialIconItem(
                        name = "Telegram",
                        bgGradient = Brush.verticalGradient(listOf(Color(0xFF229ED9), Color(0xFF177FBC))),
                        icon = TelegramIcon,
                        onClick = { openUrl(context, "https://t.me/+8801600180139") }
                    )
                    SocialIconItem(
                        name = "Twitter",
                        bgGradient = Brush.verticalGradient(listOf(Color(0xFF15202B), Color(0xFF000000))),
                        icon = TwitterXIcon,
                        onClick = { openUrl(context, "https://x.com/hridoyeasin63") }
                    )
                    SocialIconItem(
                        name = "Threads",
                        bgGradient = Brush.verticalGradient(listOf(Color(0xFF262626), Color(0xFF000000))),
                        icon = ThreadsIcon,
                        onClick = { openUrl(context, "https://www.threads.net/@hridoyhasan6304") }
                    )
                }
            }
        },
        containerColor = Color.White,
        shape = RoundedCornerShape(16.dp)
    )
}

private fun openUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        context.startActivity(intent)
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, "লিংকটি খোলার মতো কোনো অ্যাপ পাওয়া যায়নি", android.widget.Toast.LENGTH_SHORT).show()
    }
}

data class AppAuthUser(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String?,
    val isSimulated: Boolean
)

data class DisplayFieldSettings(
    val showAbsentDeduction: Boolean = true,
    val showAdvance: Boolean = true,
    val showOtSalary: Boolean = true,
    val showNightBill: Boolean = true,
    val showBonus: Boolean = true,
    val showOtRate: Boolean = true,
    val showSalary: Boolean = true
)

fun formatHours(value: Double): String {
    return if (value % 1.0 == 0.0) {
        value.toInt().toString()
    } else {
        String.format(java.util.Locale.US, "%.1f", value)
    }
}

@Composable
fun AppSettingsDialog(
    currentDisplaySettings: DisplayFieldSettings,
    currentOffDayOfWeek: Int = Calendar.FRIDAY,
    currentCustomizeNightBill: Boolean = false,
    currentCustomizeNastaBill: Boolean = false,
    onDismissRequest: () -> Unit,
    onSave: (DisplayFieldSettings, Int, Boolean, Boolean) -> Unit,
    onOpenUserGuide: () -> Unit = {}
) {
    val context = LocalContext.current

    var showAbsentDeduction by remember(currentDisplaySettings) { mutableStateOf(currentDisplaySettings.showAbsentDeduction) }
    var showAdvance by remember(currentDisplaySettings) { mutableStateOf(currentDisplaySettings.showAdvance) }
    var showOtSalary by remember(currentDisplaySettings) { mutableStateOf(currentDisplaySettings.showOtSalary) }

    var selectedOffDay by remember(currentOffDayOfWeek) { mutableStateOf(currentOffDayOfWeek) }
    var offDayDropdownExpanded by remember { mutableStateOf(false) }
    var customizeNightBill by remember(currentCustomizeNightBill) { mutableStateOf(currentCustomizeNightBill) }
    var customizeNastaBill by remember(currentCustomizeNastaBill) { mutableStateOf(currentCustomizeNastaBill) }

    var reminderEnabled by remember { mutableStateOf(com.example.util.ReminderHelper.isEnabled(context)) }
    var reminderHour by remember { mutableStateOf(com.example.util.ReminderHelper.getHour(context)) }
    var reminderMinute by remember { mutableStateOf(com.example.util.ReminderHelper.getMinute(context)) }

    val weekDayOptions = remember {
        listOf(
            Calendar.FRIDAY to "শুক্রবার (Friday)",
            Calendar.SATURDAY to "শনিবার (Saturday)",
            Calendar.SUNDAY to "রবিবার (Sunday)",
            Calendar.MONDAY to "সোমবার (Monday)",
            Calendar.TUESDAY to "মঙ্গলবার (Tuesday)",
            Calendar.WEDNESDAY to "বুধবার (Wednesday)",
            Calendar.THURSDAY to "বৃহস্পতিবার (Thursday)"
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            reminderEnabled = false
            Toast.makeText(context, "নোটিফিকেশন পারমিশন না দিলে রিমাইন্ডার দেখাবে না", Toast.LENGTH_LONG).show()
        }
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            Button(
                onClick = {
                    com.example.util.ReminderHelper.saveAndApplySettings(
                        context = context,
                        enabled = reminderEnabled,
                        hour = reminderHour,
                        minute = reminderMinute
                    )

                    Toast.makeText(context, "Settings saved successfully", Toast.LENGTH_SHORT).show()
                    onSave(
                        DisplayFieldSettings(
                            showAbsentDeduction = showAbsentDeduction,
                            showAdvance = showAdvance,
                            showOtSalary = showOtSalary,
                            showNightBill = customizeNightBill,
                            showBonus = currentDisplaySettings.showBonus,
                            showOtRate = currentDisplaySettings.showOtRate,
                            showSalary = currentDisplaySettings.showSalary
                        ),
                        selectedOffDay,
                        customizeNightBill,
                        customizeNastaBill
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A085)),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Save", fontWeight = FontWeight.Bold, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Cancel", color = Color.Gray)
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = Color(0xFF1ABC9C),
                    modifier = Modifier.size(26.dp)
                )
                Text(
                    text = "Settings",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF2C3E50)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Section 1: Daily Reminder
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF8F9FA)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ওটি রিমাইন্ডার",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF2C3E50),
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = reminderEnabled,
                                onCheckedChange = { checked ->
                                    if (checked && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                        val hasPerm = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (!hasPerm) {
                                            reminderEnabled = true
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            return@Switch
                                        }
                                    }
                                    reminderEnabled = checked
                                },
                                modifier = Modifier.testTag("daily_reminder_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = Color(0xFF1ABC9C)
                                )
                            )
                        }

                        if (reminderEnabled) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White)
                                    .clickable {
                                        android.app.TimePickerDialog(
                                            context,
                                            { _, selectedHour, selectedMinute ->
                                                reminderHour = selectedHour
                                                reminderMinute = selectedMinute
                                            },
                                            reminderHour,
                                            reminderMinute,
                                            false
                                        ).show()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("reminder_time_picker_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Notifications,
                                        contentDescription = "Reminder time",
                                        tint = Color(0xFF16A085),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "সময়",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xFF2C3E50)
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .background(Color(0xFFE0F2F1), shape = RoundedCornerShape(6.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = com.example.util.ReminderHelper.formatTime12Hour(reminderHour, reminderMinute),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF00695C)
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 2: Off Day & Bills
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF8F9FA)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Off Day dropdown selector (Friday to Thursday)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "ছুটির দিন",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF2C3E50),
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Box {
                                val selectedLabel = weekDayOptions.firstOrNull { it.first == selectedOffDay }?.second
                                    ?: "শুক্রবার (Friday)"
                                Row(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White)
                                        .border(1.dp, Color(0xFFDDE3EA), RoundedCornerShape(8.dp))
                                        .clickable { offDayDropdownExpanded = true }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("off_day_selector"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = selectedLabel,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF1A1A1A)
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "Select off day",
                                        tint = Color(0xFF16A085)
                                    )
                                }

                                DropdownMenu(
                                    expanded = offDayDropdownExpanded,
                                    onDismissRequest = { offDayDropdownExpanded = false },
                                    modifier = Modifier.background(Color.White)
                                ) {
                                    weekDayOptions.forEach { (dayConst, label) ->
                                        val isChosen = dayConst == selectedOffDay
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text(
                                                        text = label,
                                                        fontSize = 13.sp,
                                                        fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (isChosen) Color(0xFF16A085) else Color(0xFF2C3E50)
                                                    )
                                                    if (isChosen) {
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Icon(
                                                            imageVector = Icons.Default.Check,
                                                            contentDescription = "Selected",
                                                            tint = Color(0xFF16A085),
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            onClick = {
                                                selectedOffDay = dayConst
                                                offDayDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Night bill toggle (default OFF)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White)
                                .clickable { customizeNightBill = !customizeNightBill }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Night bill",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF2C3E50),
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = customizeNightBill,
                                onCheckedChange = { customizeNightBill = it },
                                modifier = Modifier.testTag("customize_night_bill_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = Color(0xFF1ABC9C)
                                )
                            )
                        }

                        // Others bill toggle (default OFF)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White)
                                .clickable { customizeNastaBill = !customizeNastaBill }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Others bill",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF2C3E50),
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = customizeNastaBill,
                                onCheckedChange = { customizeNastaBill = it },
                                modifier = Modifier.testTag("customize_nasta_bill_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = Color(0xFF1ABC9C)
                                )
                            )
                        }
                    }
                }

                // Section 3: Field Visibility
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF8F9FA)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "সেলারি ফিল্ড",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF2C3E50)
                        )

                        // 1. Absent
                        FieldVisibilityToggleRow(
                            label = "Absent",
                            isChecked = showAbsentDeduction,
                            badgeColor = Color(0xFFFFCDD2),
                            onCheckedChange = { showAbsentDeduction = it }
                        )

                        // 2. Advance
                        FieldVisibilityToggleRow(
                            label = "Advance",
                            isChecked = showAdvance,
                            badgeColor = Color(0xFFFFF9C4),
                            onCheckedChange = { showAdvance = it }
                        )

                        // 3. OT Salary (GOT)
                        FieldVisibilityToggleRow(
                            label = "OT Salary (GOT)",
                            isChecked = showOtSalary,
                            badgeColor = Color(0xFFB2DFDB),
                            onCheckedChange = { showOtSalary = it }
                        )
                    }
                }

                // Section 4: User and manual guide (Bottom option)
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE0F2F1)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenUserGuide() }
                        .testTag("open_user_manual_guide_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF16A085))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = "User and manual guide",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "User and manual guide",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF065F46)
                            )
                            Text(
                                text = "অ্যাপ ব্যবহারের নিয়ম ও বিস্তারিত গাইড পড়ুন",
                                fontSize = 11.sp,
                                color = Color(0xFF0F766E)
                            )
                        }
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Open guide",
                            tint = Color(0xFF065F46),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        },
        containerColor = Color.White,
        shape = RoundedCornerShape(16.dp)
    )
}

@Composable
fun FieldVisibilityToggleRow(
    label: String,
    isChecked: Boolean,
    badgeColor: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White)
            .clickable { onCheckedChange(!isChecked) }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
            )
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (isChecked) Color(0xFF2C3E50) else Color.Gray
            )
        }

        Switch(
            checked = isChecked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF1ABC9C)
            )
        )
    }
}

