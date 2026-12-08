package ai.olli.devicesetup.sample.ui

import android.widget.EditText
import android.widget.ImageButton
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged

/**
 * Clear button of a text field: shown while the field has text and is enabled; tapping it empties
 * the field, removes its error and gives it the focus.
 */
fun EditText.attachClearButton(button: ImageButton) {
    fun render() = updateClearButton(button)
    doAfterTextChanged { render() }
    button.setOnClickListener {
        setText("")
        error = null
        requestFocus()
    }
    render()
}

/** Shows [button] while this field is enabled and has text. Call it after changing isEnabled. */
fun EditText.updateClearButton(button: ImageButton) {
    button.isVisible = isEnabled && !text.isNullOrEmpty()
}
