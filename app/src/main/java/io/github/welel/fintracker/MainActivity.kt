package io.github.welel.fintracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.welel.fintracker.feature.home.HomeScreen
import io.github.welel.fintracker.feature.welcome.WelcomeScreen

internal const val START_DESTINATION = "welcome"
private const val HOME_DESTINATION = "home"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle =
                SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                ),
            navigationBarStyle =
                SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                ),
        )
        setContent {
            val colorScheme =
                lightColorScheme(
                    primary = Color(0xFF164D3B),
                    onPrimary = Color.White,
                    background = colorResource(R.color.screen_background),
                    onBackground = Color(0xFF202923),
                    surface = colorResource(R.color.screen_background),
                    onSurface = Color(0xFF202923),
                )
            MaterialTheme(colorScheme = colorScheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val navController = rememberNavController()
                    NavHost(navController, startDestination = START_DESTINATION) {
                        composable(START_DESTINATION) {
                            WelcomeScreen(
                                onStart = {
                                    navController.navigate(HOME_DESTINATION) {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }
                        composable(HOME_DESTINATION) { HomeScreen() }
                    }
                }
            }
        }
    }
}
