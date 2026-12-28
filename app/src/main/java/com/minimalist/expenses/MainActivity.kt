package com.minimalist.expenses

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.minimalist.expenses.ui.ExpenseRoot
import com.minimalist.expenses.ui.ExpenseTheme
import com.minimalist.expenses.ui.ExpenseViewModel
import com.minimalist.expenses.ui.LocalFeedbackConfig
import com.minimalist.expenses.ui.FeedbackConfig

class MainActivity : ComponentActivity() {

    private val viewModel: ExpenseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ExpenseTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    // Feel & Finish pass: provision the sensory vocabulary once,
                    // above ExpenseRoot, so every screen reads the same toggles.
                    val hapticsEnabled by viewModel.hapticsEnabled.collectAsState()
                    val soundEnabled by viewModel.feedbackSoundEnabled.collectAsState()
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalFeedbackConfig provides FeedbackConfig(
                            hapticsEnabled = hapticsEnabled,
                            soundEnabled = soundEnabled
                        )
                    ) {
                        ExpenseRoot(viewModel)
                    }
                }
            }
        }
    }
}
