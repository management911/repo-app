package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.data.AiAndroidPortService
import com.example.data.RepoInspectorRepository
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.ui.MainViewModel
import com.example.ui.Repo2ApkApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val database = AppDatabase.getInstance(applicationContext)
        val preferences = PreferencesRepository(applicationContext)
        val aiPortService = AiAndroidPortService()
        val repository = RepoInspectorRepository(
            dao = database.repoDao(),
            preferences = preferences,
            aiPortService = aiPortService
        )
        val viewModel = ViewModelProvider(
            this,
            MainViewModel.Factory(repository)
        )[MainViewModel::class.java]

        setContent {
            Repo2ApkApp(viewModel = viewModel)
        }
    }
}
