package dev.gruebling.navi.feature.login

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.gruebling.navi.core.data.session.LoginResult
import dev.gruebling.navi.core.data.session.SessionManager
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class LoginUiState(
    val serverUrl: String = "",
    val apiKey: String = "",
    val inProgress: Boolean = false,
    val error: LoginResult? = null,
) {
    val canSubmit: Boolean get() = !inProgress && serverUrl.isNotBlank() && apiKey.isNotBlank()
    val isPlainHttp: Boolean get() = serverUrl.trim().startsWith("http://", ignoreCase = true)
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val session: SessionManager,
) : ViewModel() {
    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    init {
        // After a logout or the switch from passwords to API keys: the server stays, only the key is new.
        viewModelScope.launch {
            val last = session.lastServerUrl() ?: return@launch
            _state.update { if (it.serverUrl.isEmpty()) it.copy(serverUrl = last) else it }
        }
    }

    fun onServerUrlChange(value: String) = _state.update { it.copy(serverUrl = value, error = null) }
    fun onApiKeyChange(value: String) = _state.update { it.copy(apiKey = value, error = null) }

    /** On success the session state flips to LoggedIn and the app leaves this screen by itself. */
    fun submit() {
        val current = _state.value
        if (!current.canSubmit) return
        _state.update { it.copy(inProgress = true, error = null) }
        viewModelScope.launch {
            val result = session.login(current.serverUrl, current.apiKey)
            _state.update {
                it.copy(inProgress = false, error = result.takeUnless { r -> r is LoginResult.Success })
            }
        }
    }
}
