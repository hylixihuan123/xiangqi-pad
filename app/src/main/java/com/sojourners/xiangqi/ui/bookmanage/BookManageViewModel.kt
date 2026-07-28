package com.sojourners.xiangqi.ui.bookmanage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sojourners.xiangqi.book.BookManager
import com.sojourners.xiangqi.data.local.entity.BookConfigEntity
import com.sojourners.xiangqi.data.repository.BookConfigRepository
import com.sojourners.xiangqi.data.settings.SettingsManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BookManageState(
    val books: List<BookConfigEntity> = emptyList(),
    val currentBookPath: String = ""
)

@HiltViewModel
class BookManageViewModel @Inject constructor(
    private val bookManager: BookManager,
    private val settingsManager: SettingsManager,
    private val bookConfigRepository: BookConfigRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookManageState(
        books = emptyList(),
        currentBookPath = bookManager.currentBookPath
    ))
    val uiState: StateFlow<BookManageState> = _uiState

    init {
        loadBooks()
    }

    private fun loadBooks() {
        viewModelScope.launch {
            val books = bookConfigRepository.getAllBooksOnce()
            // 同步到 BookManager
            val pathNameMap = books.associate { it.path to it.name }
            bookManager.reloadBooks(pathNameMap)
            // 设置当前开局库
            val selectedPath = settingsManager.selectedBookPath
            if (selectedPath.isNotEmpty() && selectedPath in pathNameMap.keys) {
                bookManager.currentBookPath = selectedPath
            } else if (books.isNotEmpty()) {
                bookManager.currentBookPath = books.first().path
                settingsManager.selectedBookPath = books.first().path
            }
            _uiState.value = BookManageState(
                books = books,
                currentBookPath = bookManager.currentBookPath
            )
        }
    }

    fun selectBook(path: String) {
        bookManager.currentBookPath = path
        settingsManager.selectedBookPath = path
        _uiState.value = _uiState.value.copy(currentBookPath = path)
    }

    fun addBook(path: String, name: String) {
        viewModelScope.launch {
            val book = BookConfigEntity(
                path = path,
                name = name,
                isBuiltin = BookManager.isBuiltinBook(path),
                sortOrder = bookConfigRepository.getAllBooksOnce().size
            )
            bookConfigRepository.addBook(book)
            bookManager.addBook(path, name)
            // 如果添加的是第一个开局库，自动设为当前
            if (bookManager.currentBookPath.isEmpty()) {
                bookManager.currentBookPath = path
                settingsManager.selectedBookPath = path
            }
            loadBooks()
        }
    }

    fun renameBook(book: BookConfigEntity, newName: String) {
        viewModelScope.launch {
            bookConfigRepository.updateBook(book.copy(name = newName))
            bookManager.renameBook(book.path, newName)
            loadBooks()
        }
    }

    fun removeBook(book: BookConfigEntity) {
        viewModelScope.launch {
            bookConfigRepository.deleteBook(book)
            bookManager.removeBook(book.path)
            // 如果删除的是当前开局库，自动切换
            if (book.path == bookManager.currentBookPath) {
                val remainingBooks = bookConfigRepository.getAllBooksOnce()
                if (remainingBooks.isNotEmpty()) {
                    bookManager.currentBookPath = remainingBooks.first().path
                    settingsManager.selectedBookPath = remainingBooks.first().path
                } else {
                    bookManager.currentBookPath = ""
                    settingsManager.selectedBookPath = ""
                }
            }
            loadBooks()
        }
    }
}