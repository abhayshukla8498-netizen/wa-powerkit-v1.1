package com.example.tools

import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.databinding.ItemPdfSourceBinding

class PdfSourceAdapter(
    private val onRemoveClick: (Uri) -> Unit
) : ListAdapter<PdfSourceItem, PdfSourceAdapter.PdfSourceViewHolder>(DIFF_CALLBACK) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PdfSourceViewHolder {
        val binding = ItemPdfSourceBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return PdfSourceViewHolder(binding)
    }

    override fun onBindViewHolder(holder: PdfSourceViewHolder, position: Int) {
        holder.bind(getItem(position), position + 1)
    }

    inner class PdfSourceViewHolder(
        private val binding: ItemPdfSourceBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: PdfSourceItem, orderNumber: Int) {
            binding.tvPdfOrder.text = orderNumber.toString()
            binding.tvPdfFileName.text = item.displayName
            binding.tvPdfPageCount.text = binding.root.context.getString(
                R.string.pdf_merge_item_pages_format,
                item.pageCount
            )
            binding.btnRemovePdf.setOnClickListener { onRemoveClick(item.uri) }
        }
    }

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<PdfSourceItem>() {
            override fun areItemsTheSame(oldItem: PdfSourceItem, newItem: PdfSourceItem): Boolean {
                return oldItem.uri == newItem.uri
            }

            override fun areContentsTheSame(oldItem: PdfSourceItem, newItem: PdfSourceItem): Boolean {
                return oldItem == newItem
            }
        }
    }
}
