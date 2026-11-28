package uz.alien.voidide.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import uz.alien.voidide.editor.assist.EditSession
import uz.alien.voidide.settings.SettingsRepository

/**
 * One open workspace. For now a scratch file kept in memory while the screen lives: project
 * files, saving and running come with the next modules.
 */
class WorkspaceViewModel(private val settings: SettingsRepository) : ViewModel() {

    /** The open document and its editing help; outlives the editor view (rotation). */
    val session = EditSession(SCRATCH)

    // The view's own state while pinching, saved behind it: the stored value never pulls the
    // size back mid-gesture
    private val _textSize = MutableStateFlow(SettingsRepository.EDITOR_TEXT_SP_DEFAULT)
    val textSize: StateFlow<Float> = _textSize.asStateFlow()

    init {
        viewModelScope.launch { _textSize.value = settings.editorTextSize.first() }
    }

    fun changeTextSize(sp: Float) {
        _textSize.value = sp
        viewModelScope.launch { settings.setEditorTextSize(sp) }
    }
}

private val SCRATCH = """
    |# Scratch file: running comes later.
    |
    |def greet(name: str = "world") -> str:
    |  ""${'"'}Say hello.""${'"'}
    |  return f"Hello, {name}!"
    |
    |
    |for word in ["Python", "phone", "Void"]:
    |  print(greet(word))
    |""".trimMargin()
