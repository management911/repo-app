package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AiAndroidPortService
import com.example.data.RepoInspectorRepository
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.remote.FirestoreSyncRepository
import com.example.ui.MainViewModel
import com.example.ui.Repo2ApkApp
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.authStateFlow
import com.example.ui.auth.signOutFromGoogle
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            val authFlow = remember { Firebase.auth.authStateFlow() }
            val currentUser by authFlow.collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
            val credentialManager = remember(this) { CredentialManager.create(this) }
            val scope = rememberCoroutineScope()

            val user = currentUser
            if (user == null) {
                AuthScreen(
                    onAuthSuccess = {
                        // AuthStateListener updates currentUser reactively
                    }
                )
            } else {
                key(user.uid) {
                    val userId = user.uid
                    val mainViewModel: MainViewModel = viewModel(
                        key = userId,
                        factory = viewModelFactory {
                            initializer {
                                val app = checkNotNull(this[APPLICATION_KEY])
                                val database = AppDatabase.getInstance(app)
                                val preferences = PreferencesRepository(app)
                                val aiPortService = AiAndroidPortService()
                                val firestoreDb = FirebaseFirestore.getInstance(
                                    app.getString(R.string.firestore_database_id)
                                )
                                val firestoreSync = FirestoreSyncRepository(firestoreDb)
                                val repository = RepoInspectorRepository(
                                    dao = database.repoDao(),
                                    preferences = preferences,
                                    aiPortService = aiPortService,
                                    firestoreSync = firestoreSync,
                                    currentUserId = userId
                                )
                                MainViewModel(repository)
                            }
                        }
                    )

                    Repo2ApkApp(
                        viewModel = mainViewModel,
                        userDisplayName = user.displayName.orEmpty(),
                        userEmail = user.email.orEmpty(),
                        onSignOut = {
                            signOutFromGoogle(
                                credentialManager = credentialManager,
                                scope = scope
                            )
                        }
                    )
                }
            }
        }
    }
}
