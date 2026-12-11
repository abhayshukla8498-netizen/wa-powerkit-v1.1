package com.example.tools

import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.R
import com.example.databinding.ItemPdfPhotoBinding

data class PdfPageItem(
    val uri: Uri,
    val pageNumber: Int
)

class PdfPhotoAdapter(
    private val onRemoveClick: (Uri) -> Unit
) : ListAdapter<PdfPageItem, PdfPhotoAdapter.PhotoViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PhotoViewHolder {
        val binding = ItemPdfPhotoBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return PhotoViewHolder(binding)
    }

    override fun onBindViewHolder(holder: PhotoViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class PhotoViewHolder(
        private val binding: ItemPdfPhotoBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: PdfPageItem) {
            val ctx = binding.root.context
            binding.tvPdfPageBadge.text = ctx.getString(R.string.pdf_page_badge_format, item.pageNumber)

            Glide.with(binding.ivPdfPhotoThumb)
                .load(item.uri)
                .override(260, 330)
                .dontAnimate()
                .centerCrop()
                .into(binding.ivPdfPhotoThumb)

            binding.btnRemovePhoto.setOnClickListener {
                onRemoveClick(item.uri)
            }
        }
    }

    companion object {
        private val DiffCallback = object : DiffUtil.ItemCallback<PdfPageItem>() {
            override fun areItemsTheSame(oldItem: PdfPageItem, newItem: PdfPageItem): Boolean =
                oldItem.uri == newItem.uri

            override fun areContentsTheSame(oldItem: PdfPageItem, newItem: PdfPageItem): Boolean =
                oldItem == newItem
        }
    }
}
