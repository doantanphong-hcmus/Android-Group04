package com.tangkinhcac.app.feature.library

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.tangkinhcac.app.R

internal class FeaturedBookAdapter(
    private val books: List<LibraryBook>,
    private val onBookSelected: (String) -> Unit,
) : RecyclerView.Adapter<FeaturedBookAdapter.BookHolder>() {
    class BookHolder(
        view: View,
    ) : RecyclerView.ViewHolder(view) {
        init {
            view.clipToOutline = true
        }

        val cover: ImageView = view.findViewById(R.id.library_featured_cover)
        val title: TextView = view.findViewById(R.id.library_featured_book_title)
        val author: TextView = view.findViewById(R.id.library_featured_book_author)
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): BookHolder = BookHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_featured_book, parent, false))

    override fun onBindViewHolder(
        holder: BookHolder,
        position: Int,
    ) {
        val book = books[position]
        holder.cover.setImageResource(book.coverResId)
        holder.title.text = book.title
        holder.author.text = book.author
        holder.itemView.setOnClickListener { onBookSelected(book.id) }
    }

    override fun getItemCount(): Int = books.size
}
