package xendroid.compose.ui.keymap

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import xendroid.compose.data.GameButton
import xendroid.compose.data.GameButtons
import xendroid.compose.data.KeymapEdits
import xendroid.compose.data.KeymapStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class KeymapRow(val button: GameButton, val boundKey: Int)   // boundKey 0 = cleared

data class KeymapUiState(
    val rows: List<KeymapRow> = emptyList(),
    val vibrate: Boolean = false,
    /** 15o: buttons sharing a key with another (one of them does nothing), and changed ones. */
    val shared: Set<Int> = emptySet(),
    val changed: Set<Int> = emptySet(),
    val player: Int = 0,
)

/** 15o: binding a key another button had traded the two: [index] took it from [from]. */
data class KeymapSwap(val index: Int, val from: Int)

class KeymapViewModel(private val store: KeymapStore) : ViewModel() {

    private val selectedPlayer = MutableStateFlow(0)

    fun selectPlayer(player: Int) {
        if (player in 0..3) selectedPlayer.value = player
    }

    val state: StateFlow<KeymapUiState> =
        combine(selectedPlayer, store.allBindings, store.vibrateEnabled) { player, profiles, vibrate ->
            val bindings = profiles[player] ?: GameButtons.ALL.associate { it.index to it.defaultAndroidKey }
            KeymapUiState(
                rows = GameButtons.ALL.map { b -> KeymapRow(b, bindings[b.index] ?: b.defaultAndroidKey) },
                vibrate = vibrate,
                shared = KeymapEdits.duplicates(bindings),
                changed = KeymapEdits.changed(bindings),
                player = player,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KeymapUiState())

    private val _swap = MutableStateFlow<KeymapSwap?>(null)
    val swap: StateFlow<KeymapSwap?> = _swap.asStateFlow()

    /** A key held by another button trades places (15o), so no key ends up on two buttons. */
    fun onKeyCaptured(index: Int, androidKeyCode: Int) = viewModelScope.launch {
        val player = selectedPlayer.value
        val current = store.allBindings.first()[player] ?: GameButtons.ALL.associate { it.index to it.defaultAndroidKey }
        val bind = KeymapEdits.bind(current, index, androidKeyCode)
        store.setBindings(bind.changes, player)
        _swap.value = bind.swappedWith?.let { KeymapSwap(index, it) }
    }

    fun onSwapShown() { _swap.value = null }

    fun onSwapFaceButtons() = viewModelScope.launch {
        store.setBindings(KeymapEdits.swapFaceButtons(store.allBindings.first()[selectedPlayer.value] ?: GameButtons.ALL.associate { it.index to it.defaultAndroidKey }), selectedPlayer.value)
    }

    fun onClear(index: Int) = viewModelScope.launch { store.clearBinding(index, selectedPlayer.value) }

    fun onResetDefaults() = viewModelScope.launch { store.resetToDefaults(selectedPlayer.value) }

    fun onVibrateChanged(enabled: Boolean) = viewModelScope.launch { store.setVibrate(enabled) }
}
