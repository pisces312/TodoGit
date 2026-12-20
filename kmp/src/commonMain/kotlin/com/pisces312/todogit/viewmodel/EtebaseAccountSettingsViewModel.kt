package com.pisces312.todogit.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.pisces312.todogit.analytics.Constants
import com.pisces312.todogit.auth.serverUrlError
import com.pisces312.todogit.analytics.Reporting
import com.pisces312.todogit.compose.settings.EtebaseAccountState
import com.pisces312.todogit.data.UUIDHelper
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.etebase.EtebaseClientFactory
import com.pisces312.todogit.http.ConnectionException
import com.pisces312.todogit.http.UnauthorizedException
import com.pisces312.todogit.resources.getString
import com.pisces312.todogit.security.Encryption
import com.pisces312.todogit.service.TaskDeleter
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.etebase_url
import todogit.kmp.generated.resources.error_adding_account
import todogit.kmp.generated.resources.invalid_username_or_password
import todogit.kmp.generated.resources.network_error
import todogit.kmp.generated.resources.password_required
import todogit.kmp.generated.resources.url_required
import todogit.kmp.generated.resources.username_required

@OptIn(ExperimentalCoroutinesApi::class)
open class EtebaseAccountSettingsViewModel(
    private val caldavDao: CaldavDao,
    private val clientProvider: EtebaseClientFactory,
    private val encryption: Encryption,
    private val taskDeleter: TaskDeleter,
    private val reporting: Reporting,
) : ViewModel() {

    private val accountId = MutableStateFlow<Long?>(null)
    private val _state = MutableStateFlow(EtebaseAccountState())
    val state: StateFlow<EtebaseAccountState> = _state

    private var seededAccountId: Long? = null

    init {
        viewModelScope.launch {
            accountId
                .filterNotNull()
                .flatMapLatest { caldavDao.watchAccount(it) }
                .collect { account ->
                    if (account != null && seededAccountId != account.id) {
                        seedFrom(account)
                    } else {
                        _state.update { it.copy(account = account, loaded = true) }
                    }
                }
        }
    }

    fun setAccountId(id: Long) {
        accountId.value = id
    }

    suspend fun setAccount(account: CaldavAccount) {
        seedFrom(account)
        accountId.value = account.id
    }

    private suspend fun seedFrom(account: CaldavAccount) {
        val defaultUrl = getString(Res.string.etebase_url)
        val hasCustomUrl = !account.url.isNullOrBlank() && account.url != defaultUrl
        seededAccountId = account.id
        _state.value = EtebaseAccountState(
            url = account.url.orEmpty(),
            username = account.username.orEmpty(),
            password = "",
            displayName = account.name.orEmpty(),
            account = account,
            loaded = true,
            showUrl = hasCustomUrl,
            hasCustomUrl = hasCustomUrl,
        )
    }

    fun setUrl(value: String) {
        _state.update { it.copy(url = value, urlError = null) }
    }

    fun setUsername(value: String) {
        _state.update { it.copy(username = value, usernameError = null) }
    }

    fun setPassword(value: String) {
        _state.update { it.copy(password = value, passwordError = null) }
    }

    fun setDisplayName(value: String) {
        _state.update { it.copy(displayName = value) }
    }

    fun setShowUrl(value: Boolean) {
        _state.update { it.copy(showUrl = value) }
    }

    fun dismissSnackbar() {
        _state.update { it.copy(snackbar = null) }
    }

    fun save(onComplete: () -> Unit) {
        if (_state.value.isLoading) return
        viewModelScope.launch {
            if (validate()) {
                submit(onComplete)
            }
        }
    }

    private suspend fun validate(): Boolean {
        val s = _state.value
        val urlValue = s.url.trim()
        val usernameValue = s.username.trim()
        val passwordValue = s.password
        val isEditing = accountId.value != null

        var urlError: String? = null
        var usernameError: String? = null
        var passwordError: String? = null

        if (s.showUrl && urlValue.isNotEmpty()) {
            serverUrlError(urlValue)?.let { urlError = getString(it) }
        }

        if (usernameValue.isEmpty()) {
            usernameError = getString(Res.string.username_required)
        }

        if (!isEditing && passwordValue.isEmpty()) {
            passwordError = getString(Res.string.password_required)
        }

        val failed = urlError != null || usernameError != null || passwordError != null
        if (failed) {
            _state.update {
                it.copy(
                    urlError = urlError,
                    usernameError = usernameError,
                    passwordError = passwordError,
                )
            }
        }
        return !failed
    }

    private suspend fun submit(onComplete: () -> Unit) {
        val s = _state.value
        val usernameValue = s.username.trim()
        val passwordValue = s.password
        val nameValue = s.displayName.trim()
        val effectiveName = nameValue.ifEmpty { usernameValue }
        val editingId = accountId.value
        val urlValue = if (s.showUrl) s.url.trim().ifEmpty { getString(Res.string.etebase_url) } else getString(Res.string.etebase_url)

        if (editingId != null) {
            val currentAccount = s.account
            if (currentAccount == null) {
                Logger.w { "Etebase account $editingId no longer exists" }
                onComplete()
                return
            }
            val credentialsChanged = urlValue != (currentAccount.url ?: "") ||
                    usernameValue != (currentAccount.username ?: "") ||
                    passwordValue.isNotEmpty()

            if (credentialsChanged) {
                _state.update { it.copy(isLoading = true) }
                try {
                    val currentSession = encryption.decrypt(currentAccount.password) ?: ""
                    val session = if (passwordValue.isEmpty()) {
                        clientProvider
                            .forUrl(
                                url = urlValue,
                                username = usernameValue,
                                password = null,
                                session = currentSession,
                                foreground = true,
                            )
                            .getSession()
                    } else {
                        clientProvider
                            .forUrl(
                                url = urlValue,
                                username = usernameValue,
                                password = passwordValue,
                                foreground = true,
                            )
                            .getSession()
                    }
                    updateAccount(currentAccount, urlValue, effectiveName, usernameValue, session)
                    onComplete()
                } catch (e: Exception) {
                    handleError(e)
                } finally {
                    _state.update { it.copy(isLoading = false) }
                }
            } else if (s.hasChanges) {
                updateAccount(currentAccount, currentAccount.url, effectiveName, usernameValue, null)
                onComplete()
            } else {
                onComplete()
            }
        } else {
            _state.update { it.copy(isLoading = true) }
            try {
                val session = clientProvider
                    .forUrl(
                        url = urlValue,
                        username = usernameValue,
                        password = passwordValue,
                        foreground = true,
                    )
                    .getSession()
                addAccount(urlValue, effectiveName, usernameValue, session)
                reporting.logEvent(
                    "sync_add_account",
                    "type" to Constants.SYNC_TYPE_ETEBASE,
                )
                onComplete()
            } catch (e: Exception) {
                handleError(e)
            } finally {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    private suspend fun addAccount(
        url: String,
        name: String,
        username: String,
        session: String,
    ) {
        caldavDao.insert(
            CaldavAccount(
                accountType = CaldavAccount.TYPE_ETEBASE,
                name = name,
                url = url,
                username = username,
                password = encryption.encrypt(session),
                uuid = UUIDHelper.newUUID(),
            )
        )
    }

    private suspend fun updateAccount(
        current: CaldavAccount,
        url: String?,
        name: String,
        username: String,
        newSession: String?,
    ) {
        caldavDao.update(
            current.copy(
                name = name,
                url = url,
                username = username,
                password = newSession?.let { encryption.encrypt(it) } ?: current.password,
                error = "",
            )
        )
    }

    private suspend fun handleError(e: Exception) {
        Logger.e(e) { "Etebase account operation failed" }
        _state.update {
            it.copy(
                snackbar = when (e) {
                    is UnauthorizedException -> getString(Res.string.invalid_username_or_password)
                    is ConnectionException -> getString(Res.string.network_error)
                    else -> getString(Res.string.error_adding_account, e.message ?: "")
                }
            )
        }
    }

    fun delete(onComplete: () -> Unit) {
        viewModelScope.launch {
            _state.value.account?.let {
                try {
                    clientProvider.forAccount(it).logout()
                } catch (e: Exception) {
                    Logger.e(e) { "Etebase logout failed" }
                }
                taskDeleter.delete(it)
            }
            onComplete()
        }
    }
}
