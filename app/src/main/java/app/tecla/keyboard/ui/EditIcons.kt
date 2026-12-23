package app.tecla.keyboard.ui

import androidx.annotation.DrawableRes
import app.tecla.keyboard.R
import app.tecla.keyboard.model.EditCommand

/** The icon of each edit command. */
@get:DrawableRes
val EditCommand.icon: Int?
    get() = when (this) {
        EditCommand.NONE -> null
        EditCommand.SELECT -> R.drawable.ic_edit_select
        EditCommand.GROW -> R.drawable.ic_edit_grow
        EditCommand.SELECT_ALL -> R.drawable.ic_edit_select_all
        EditCommand.COPY -> R.drawable.ic_edit_copy
        EditCommand.CUT -> R.drawable.ic_edit_cut
        EditCommand.PASTE -> R.drawable.ic_edit_paste
        EditCommand.PASTE_PLAIN -> R.drawable.ic_edit_paste_plain
        EditCommand.UNDO -> R.drawable.ic_edit_undo
        EditCommand.REDO -> R.drawable.ic_edit_redo
        EditCommand.CASE -> R.drawable.ic_edit_case
        EditCommand.DELETE -> R.drawable.ic_edit_delete
        EditCommand.DELETE_LINE -> R.drawable.ic_edit_delete_line
        EditCommand.DUPLICATE_LINE -> R.drawable.ic_edit_duplicate_line
        EditCommand.LINE_UP -> R.drawable.ic_edit_line_up
        EditCommand.LINE_DOWN -> R.drawable.ic_edit_line_down
        EditCommand.NEW_LINE_BELOW -> R.drawable.ic_edit_new_line
        EditCommand.WORD_LEFT -> R.drawable.ic_edit_word_left
        EditCommand.WORD_RIGHT -> R.drawable.ic_edit_word_right
        EditCommand.LINE_START -> R.drawable.ic_edit_line_start
        EditCommand.LINE_END -> R.drawable.ic_edit_line_end
        EditCommand.TEXT_START -> R.drawable.ic_edit_text_start
        EditCommand.TEXT_END -> R.drawable.ic_edit_text_end
    }
