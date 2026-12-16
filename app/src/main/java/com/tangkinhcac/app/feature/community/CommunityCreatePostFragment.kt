package com.tangkinhcac.app.feature.community

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.text.InputFilter
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.CommunityUpload
import com.tangkinhcac.app.ui.applySystemBarPadding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

class CommunityCreatePostFragment : Fragment(R.layout.fragment_community_create_post) {
    private val postId get() = arguments?.getLong("post_id")?.takeIf { it > 0 }
    private val viewModel: CommunityComposerViewModel by viewModels {
        viewModelFactory {
            initializer {
                CommunityComposerViewModel(
                    communityApp.communityRepository,
                    postId,
                    communityApp.authRepository,
                )
            }
        }
    }
    private val imagePicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) readImage(uri)
        }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        view.applySystemBarPadding()
        view.findViewById<TextView>(R.id.community_screen_title).setText(
            if (postId == null) R.string.community_create_title else R.string.social_edit,
        )
        view.findViewById<View>(R.id.community_screen_back).setOnClickListener { back() }
        view.findViewById<View>(R.id.community_screen_menu).isVisible = false
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) { back() }
        val input = view.findViewById<EditText>(R.id.community_editor_input)
        input.filters = arrayOf(InputFilter.LengthFilter(5000))
        input.setText(viewModel.state.value.body)
        input.doAfterTextChanged { viewModel.body(it.toString()) }
        val visibility =
            view.findViewById<TextView>(R.id.community_create_audience_value).apply {
                setOnClickListener {
                    val options =
                        arrayOf(
                            getString(R.string.community_create_audience_public),
                            getString(R.string.community_create_audience_private),
                        )
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.community_create_audience)
                        .setSingleChoiceItems(
                            options,
                            if (viewModel.state.value.visibility ==
                                "private"
                            ) {
                                1
                            } else {
                                0
                            },
                        ) { dialog, index ->
                            viewModel.visibility(if (index == 0) "public" else "private")
                            dialog.dismiss()
                        }.show()
                }
            }
        view.findViewById<View>(R.id.community_create_audience_option).setOnClickListener {
            if (visibility.isEnabled) visibility.performClick()
        }
        val book = view.findViewById<TextView>(R.id.community_create_book_value)
        view.findViewById<View>(R.id.community_create_book_option).setOnClickListener {
            if (book.isEnabled) showBookPicker()
        }
        val topics = view.findViewById<TextView>(R.id.community_create_topics_value)
        view.findViewById<View>(R.id.community_create_topics_option).setOnClickListener {
            if (topics.isEnabled) showTopics()
        }
        val addImage = view.findViewById<View>(R.id.community_create_photo_option)
        addImage.setOnClickListener { imagePicker.launch("image/*") }
        val images = view.findViewById<LinearLayout>(R.id.community_create_images)
        val saveDraft = view.findViewById<TextView>(R.id.community_create_draft)
        saveDraft.setOnClickListener { viewModel.save(false) }
        val publish = view.findViewById<TextView>(R.id.community_create_publish)
        publish.setOnClickListener { viewModel.save(true) }
        var previousImages = viewModel.state.value.images
        var imagesRendered = false
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    if (state.saved) {
                        if (findNavController().currentDestination?.id ==
                            R.id.communityCreatePostFragment
                        ) {
                            findNavController().navigateUp()
                        }
                        return@collect
                    }
                    if (input.text.toString() != state.body) input.setText(state.body)
                    val enabled =
                        state.loaded &&
                            !state.isLoading &&
                            !state.isSaving &&
                            !state.isUploading &&
                            !state.isPreparingImage
                    view.findViewById<TextView>(R.id.community_create_author).apply {
                        text = state.authorName
                        isVisible = state.authorName != null
                    }
                    input.isEnabled = enabled
                    visibility.isEnabled = enabled
                    book.isEnabled = enabled
                    topics.isEnabled = enabled
                    addImage.isEnabled = enabled && state.images.size < 5
                    saveDraft.isEnabled = enabled
                    publish.isEnabled = enabled
                    saveDraft.isVisible = !state.published
                    publish.setText(
                        if (state.published) R.string.social_save_changes else R.string.community_create_publish,
                    )
                    visibility.setText(
                        if (state.visibility ==
                            "public"
                        ) {
                            R.string.community_create_audience_public
                        } else {
                            R.string.community_create_audience_private
                        },
                    )
                    book.text = state.book?.title ?: getString(R.string.social_no_book)
                    topics.text = getString(R.string.social_topics_selected, state.selectedTopics.size)
                    view.findViewById<View>(R.id.community_screen_progress).isVisible =
                        state.isLoading ||
                        state.isSaving ||
                        state.isUploading
                    communityStatus(view, state.error, false) { viewModel.load() }
                    if (!imagesRendered || previousImages != state.images) {
                        images.removeAllViews()
                        state.images.forEach { image ->
                            val item =
                                LayoutInflater
                                    .from(
                                        requireContext(),
                                    ).inflate(R.layout.item_community_editor_image, images, false)
                            val preview = item.findViewById<ImageView>(R.id.community_create_photo_preview)
                            preview.setOnClickListener { showCommunityImage(image.url) }
                            communityImage(preview, image.url)
                            item.findViewById<View>(R.id.community_create_remove_photo).setOnClickListener {
                                if (viewModel.state.value.isSaving ||
                                    viewModel.state.value.isUploading ||
                                    viewModel.state.value.isPreparingImage
                                ) {
                                    return@setOnClickListener
                                }
                                viewModel.removeImage(image.id)
                            }
                            images.addView(item)
                        }
                        previousImages = state.images
                        imagesRendered = true
                    }
                    for (index in 0 until images.childCount) images.getChildAt(index).isEnabled = enabled
                }
            }
        }
        viewModel.load()
    }

    private fun back() {
        val state = viewModel.state.value
        if (state.isSaving || state.isUploading || state.isPreparingImage) return
        if (state.body.isNotBlank() || state.images.isNotEmpty()) {
            communityConfirm(R.string.social_discard_confirm) { findNavController().navigateUp() }
        } else {
            findNavController().navigateUp()
        }
    }

    private fun showTopics() {
        val state = viewModel.state.value
        if (state.topics.isEmpty()) {
            viewModel.load()
            return
        }
        val checked = state.topics.map { it.slug in state.selectedTopics }.toBooleanArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.community_tab_topics)
            .setMultiChoiceItems(state.topics.map { it.name }.toTypedArray(), checked) { dialog, index, selected ->
                if (selected && viewModel.state.value.selectedTopics.size >= 3) {
                    (dialog as androidx.appcompat.app.AlertDialog).listView.setItemChecked(index, false)
                } else {
                    viewModel.topic(state.topics[index].slug)
                }
            }.setPositiveButton(R.string.social_close, null)
            .show()
    }

    private fun showBookPicker() {
        val content = communityColumn()
        val query = communityInput(R.string.social_search)
        content.addView(query)
        content.addView(
            communityButton(getString(R.string.social_search)) { viewModel.searchBooks(query.text.toString()) },
        )
        content.addView(communityButton(getString(R.string.social_no_book)) { viewModel.book(null) })
        val results = communityColumn()
        content.addView(
            ScrollView(requireContext()).apply { addView(results) },
            LinearLayout.LayoutParams(-1, content.dp(280)),
        )
        val more =
            communityButton(getString(R.string.community_more_content_description)) {
                viewModel.searchBooks(query.text.toString(), true)
            }
        content.addView(more)
        val dialog =
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.community_create_work)
                .setView(content)
                .setNegativeButton(R.string.social_close, null)
                .create()
        val job =
            viewLifecycleOwner.lifecycleScope.launch {
                viewModel.state.collect { state ->
                    results.removeAllViews()
                    if (state.booksLoading) {
                        results.addView(communityLabel(getString(R.string.social_loading)))
                    } else if (state.books.isEmpty()) {
                        results.addView(communityLabel(getString(R.string.social_empty)))
                    }
                    state.books.forEach { book ->
                        results.addView(
                            communityButton(book.title) {
                                viewModel.book(book)
                                dialog.dismiss()
                            },
                        )
                    }
                    more.isVisible = state.moreBooks
                    more.isEnabled = !state.booksLoading
                }
            }
        dialog.setOnDismissListener { job.cancel() }
        dialog.show()
        viewModel.searchBooks("")
    }

    private fun readImage(uri: Uri) {
        val resolver = requireContext().contentResolver
        viewModel.preparingImage(true)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val image =
                    withContext(Dispatchers.IO) {
                        val output = ByteArrayOutputStream()
                        requireNotNull(resolver.openInputStream(uri)).use { input ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val size = input.read(buffer)
                                if (size < 0) break
                                require(output.size() + size <= 5 * 1024 * 1024)
                                output.write(buffer, 0, size)
                            }
                        }
                        val bytes = output.toByteArray()
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        require(bounds.outWidth in 1..8000 && bounds.outHeight in 1..8000)
                        require(bounds.outMimeType in setOf("image/jpeg", "image/png", "image/webp"))
                        CommunityUpload(bytes, bounds.outMimeType)
                    }
                viewModel.preparingImage(false)
                viewModel.upload(image)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                viewModel.imageError()
            } finally {
                viewModel.preparingImage(false)
            }
        }
    }
}
