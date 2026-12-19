package com.example.heater

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Safety cap: heating always stops here, whatever the target. */
const val HARD_CAP_C = 45f

/** Target temperatures in °C offered to the user. */
val TARGETS = listOf(20, 25, 30, 35, 40, 45)

/** Battery temperature in °C (the closest value Android exposes to the phone's temperature). */
fun batteryTempC(context: Context): Float {
    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    return (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
}

/** Keeps one busy thread per CPU core running until heatOff() is called. */
object Burner {
    @Volatile
    var isRunning = false
        private set

    fun heatOn() {
        if (isRunning) return
        isRunning = true
        repeat(Runtime.getRuntime().availableProcessors()) {
            Thread {
                var x = 1.000001
                while (isRunning) {
                    x = Math.sqrt(x * 1234567.891 + 1.0) + Math.sin(x)
                }
            }.apply {
                isDaemon = true
                start()
            }
        }
    }

    fun heatOff() {
        isRunning = false
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            ) {
                HeaterScreen(readTemp = { batteryTempC(this@MainActivity) })
            }
        }
    }

    // Leaving the app always stops the heating.
    override fun onStop() {
        super.onStop()
        Burner.heatOff()
    }
}

@Composable
fun HeaterScreen(readTemp: () -> Float) {
    var target by remember { mutableIntStateOf(30) }
    var running by remember { mutableStateOf(false) }
    var temp by remember { mutableFloatStateOf(readTemp()) }
    var status by remember { mutableStateOf("Выбери температуру и нажми «НАГРЕВ»") }

    val currentTarget by rememberUpdatedState(target)
    val runningNow by rememberUpdatedState(running)

    // Polls the battery temperature every 2 seconds and enforces the target and the cap.
    LaunchedEffect(Unit) {
        while (true) {
            temp = readTemp()
            if (runningNow) {
                when {
                    !Burner.isRunning -> {
                        running = false
                        status = "Нагрев остановлен"
                    }
                    temp >= HARD_CAP_C -> {
                        running = false
                        Burner.heatOff()
                        status = "Защита: достигнут предел ${HARD_CAP_C.toInt()}°C"
                    }
                    temp >= currentTarget -> {
                        running = false
                        Burner.heatOff()
                        status = "Цель $currentTarget°C достигнута"
                    }
                    else -> status = "Нагреваю до $currentTarget°C…"
                }
            }
            delay(2000)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header: current temperature
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "HEATER",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "%.1f°C".format(temp),
                    fontSize = 72.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (temp >= HARD_CAP_C) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Температура батареи",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Status card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Text(
                    text = status,
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            // Target selection
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Цель",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                TARGETS.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        row.forEach { t ->
                            FilterChip(
                                selected = target == t,
                                onClick = { if (!runningNow) target = t },
                                label = { Text("$t°C") },
                                modifier = Modifier.weight(1f).height(48.dp)
                            )
                        }
                    }
                }
            }

            // Main button and warning
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        when {
                            running -> {
                                Burner.heatOff()
                                running = false
                                status = "Нагрев остановлен"
                            }
                            temp >= target -> {
                                status = "Уже $target°C или выше — выбери цель выше"
                            }
                            else -> {
                                Burner.heatOn()
                                running = true
                                status = "Нагреваю до $target°C…"
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    colors = if (running) ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    ) else ButtonDefaults.buttonColors()
                ) {
                    Text(
                        text = if (running) "СТОП" else "НАГРЕВ",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Нагрев работает только пока приложение открыто. Автостоп при цели или 45°C.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
