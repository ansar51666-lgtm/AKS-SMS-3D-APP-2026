package com.aks.smssender3d

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AksSmsScreen(this) }
    }
}

private data class Report(val number: String, val status: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AksSmsScreen(context: Context) {
    val scope = rememberCoroutineScope()
    var numbers by remember { mutableStateOf(listOf<String>()) }
    var message by remember { mutableStateOf("") }
    var delaySeconds by remember { mutableStateOf("30") }
    var simChoice by remember { mutableStateOf("Default SIM") }
    var consentConfirmed by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var current by remember { mutableIntStateOf(0) }
    var sent by remember { mutableIntStateOf(0) }
    var failed by remember { mutableIntStateOf(0) }
    var reports by remember { mutableStateOf(listOf<Report>()) }
    var status by remember { mutableStateOf("Numbers import کریں یا نیچے لکھیں۔") }
    var manualNumber by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val imported = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                    }.getOrDefault("")
                }
                val parsed = Regex("""\+?\d[\d\s\-()]{5,18}\d""").findAll(imported)
                    .map { it.value.replace(Regex("""[^\d+]"""), "") }
                    .filter { it.replace("+", "").length in 7..15 }
                    .distinct().toList()
                numbers = (numbers + parsed).distinct()
                status = "${parsed.size} نمبر فائل سے شامل ہوئے۔ TXT یا CSV فائل استعمال کریں۔"
            }
        }
    }

    fun hasPermission(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.SEND_SMS] == true) status = "SMS اجازت مل گئی۔"
        else status = "SMS بھیجنے کی اجازت نہیں ملی۔"
    }

    fun startSending() {
        if (running) return
        if (!consentConfirmed) { status = "صرف رضامندی دینے والے نمبروں کے لیے تصدیق کریں۔"; return }
        if (numbers.isEmpty()) { status = "پہلے نمبر شامل کریں۔"; return }
        if (message.isBlank()) { status = "SMS کا متن لکھیں۔"; return }
        if (numbers.size > 50) { status = "ایک سیشن میں زیادہ سے زیادہ 50 نمبر رکھیں۔"; return }
        val gap = delaySeconds.toIntOrNull()?.coerceIn(10, 3600) ?: 30
        if (!hasPermission(Manifest.permission.SEND_SMS)) {
            permissionLauncher.launch(arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.READ_PHONE_STATE))
            return
        }
        running = true
        paused = false
        current = 0
        sent = 0
        failed = 0
        reports = emptyList()
        scope.launch {
            for ((index, number) in numbers.withIndex()) {
                while (paused) delay(300)
                if (!running) break
                current = index + 1
                try {
                    val manager = chooseSmsManager(context, simChoice)
                    val parts = manager.divideMessage(message)
                    if (parts.size > 1) manager.sendMultipartTextMessage(number, null, parts, null, null)
                    else manager.sendTextMessage(number, null, message, null, null)
                    sent++
                    reports = listOf(Report(number, "Submitted to Android")) + reports
                    status = "SMS درخواست بھیج دی گئی: $number"
                } catch (e: Exception) {
                    failed++
                    reports = listOf(Report(number, "Failed: ${e.message ?: "unknown error"}")) + reports
                    status = "اس نمبر پر SMS ناکام: $number"
                }
                if (index < numbers.lastIndex && running) delay(gap * 1000L)
            }
            running = false
            paused = false
            status = if (current >= numbers.size) "عمل مکمل۔ Android نے $sent درخواستیں قبول کیں، $failed ناکام ہوئیں۔" else "عمل روک دیا گیا۔"
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF65D6FF),
        secondary = Color(0xFFB38CFF),
        background = Color(0xFF090D18),
        surface = Color(0xFF151D2D)
    )) {
        Column(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF101A32), Color(0xFF080B14))))
                .padding(16.dp)
        ) {
            Text("AKS", color = Color(0xFF65D6FF), fontSize = 34.sp)
            Text("SMS 3D SENDER", color = Color.White, fontSize = 20.sp)
            Spacer(Modifier.height(14.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF18243A))) {
                Column(Modifier.padding(14.dp)) {
                    Text("نمبرز", color = Color.White)
                    Text("${numbers.size} نمبر شامل ہیں", color = Color(0xFFB8C7DD))
                    OutlinedTextField(
                        value = manualNumber, onValueChange = { manualNumber = it },
                        label = { Text("موبائل نمبر") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val n = manualNumber.trim()
                            if (n.isNotEmpty()) { numbers = (numbers + n).distinct(); manualNumber = "" }
                        }) { Text("نمبر شامل کریں") }
                        OutlinedButton(onClick = { filePicker.launch(arrayOf("text/plain", "text/csv", "text/*")) }) {
                            Text("TXT / CSV Import")
                        }
                    }
                    OutlinedButton(onClick = { numbers = emptyList(); reports = emptyList() }) {
                        Text("تمام نمبر صاف کریں")
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = message, onValueChange = { message = it },
                label = { Text("SMS کا پیغام") }, modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = delaySeconds, onValueChange = { delaySeconds = it.filter(Char::isDigit).take(4) },
                    label = { Text("Delay (seconds)") }, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions.Default
                )
                var expanded by remember { mutableStateOf(false) }
                Box(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(simChoice) }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        listOf("Default SIM", "SIM 1", "SIM 2").forEach {
                            DropdownMenuItem(text = { Text(it) }, onClick = { simChoice = it; expanded = false })
                        }
                    }
                }
            }
            Row {
                Checkbox(checked = consentConfirmed, onCheckedChange = { consentConfirmed = it })
                Text("میں تصدیق کرتا/کرتی ہوں کہ تمام وصول کنندگان نے SMS کی رضامندی دی ہے۔", color = Color.White)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { startSending() }, enabled = !running) { Text("START") }
                OutlinedButton(onClick = { paused = !paused }, enabled = running) {
                    Text(if (paused) "RESUME" else "PAUSE")
                }
                OutlinedButton(onClick = { running = false; paused = false }) { Text("STOP") }
            }
            Spacer(Modifier.height(8.dp))
            Text("Progress: $current / ${numbers.size}     Submitted: $sent     Failed: $failed", color = Color(0xFF65D6FF))
            Text(status, color = Color.White)
            Spacer(Modifier.height(8.dp))
            Text("Reports", color = Color.White, fontSize = 18.sp)
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(reports) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF18243A)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(item.number, color = Color.White)
                            Text(item.status, color = Color(0xFFB8C7DD))
                        }
                    }
                }
            }
            Text(
                "اہم: Submitted کا مطلب صرف یہ ہے کہ Android نے SMS بھیجنے کی درخواست قبول کی؛ یہ وصولی یا Delivery کی تصدیق نہیں۔",
                color = Color(0xFFFFD18A), fontSize = 11.sp
            )
        }
    }
}

@Suppress("DEPRECATION")
private fun chooseSmsManager(context: Context, choice: String): SmsManager {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        val base = context.getSystemService(SmsManager::class.java)
        if (choice == "Default SIM") return base
    }
    val manager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
    val subscriptions = try { manager.activeSubscriptionInfoList.orEmpty() } catch (_: SecurityException) { emptyList() }
    val wantedSlot = when (choice) { "SIM 1" -> 0; "SIM 2" -> 1; else -> -1 }
    val info = if (wantedSlot >= 0) subscriptions.firstOrNull { it.simSlotIndex == wantedSlot } else null
    return if (info != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        context.getSystemService(SmsManager::class.java).createForSubscriptionId(info.subscriptionId)
    } else if (info != null) {
        SmsManager.getSmsManagerForSubscriptionId(info.subscriptionId)
    } else {
        SmsManager.getDefault()
    }
}
