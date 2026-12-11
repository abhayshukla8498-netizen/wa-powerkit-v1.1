package com.example.tools

import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.databinding.ItemCaptionCardBinding

class CaptionAdapter(
    private val onCopyClick: (CaptionItem) -> Unit,
    private val onSendWhatsAppClick: (CaptionItem) -> Unit
) : ListAdapter<CaptionItem, CaptionAdapter.CaptionViewHolder>(DiffCallback) {

    private var copiedId: String? = null

    fun markCopied(id: String) {
        val prev = copiedId
        copiedId = id
        if (prev != null) {
            val prevIdx = currentList.indexOfFirst { it.id == prev }
            if (prevIdx >= 0) notifyItemChanged(prevIdx, PAYLOAD_COPY)
        }
        val idx = currentList.indexOfFirst { it.id == id }
        if (idx >= 0) notifyItemChanged(idx, PAYLOAD_COPY)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CaptionViewHolder {
        val binding = ItemCaptionCardBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return CaptionViewHolder(binding)
    }

    override fun onBindViewHolder(holder: CaptionViewHolder, position: Int) {
        holder.bind(getItem(position), animate = false)
    }

    override fun onBindViewHolder(
        holder: CaptionViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.contains(PAYLOAD_COPY)) {
            holder.updateCopyIcon(getItem(position), animate = true)
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    inner class CaptionViewHolder(
        private val binding: ItemCaptionCardBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: CaptionItem, animate: Boolean) {
            binding.tvCaptionCategory.text = item.category.label
            binding.tvCaptionText.text = item.text
            updateCopyIcon(item, animate)

            binding.cardCaptionItem.setOnClickListener { onCopyClick(item) }
            binding.btnCopyCaption.setOnClickListener { onCopyClick(item) }
            binding.btnSendCaptionWhatsApp.setOnClickListener { onSendWhatsAppClick(item) }
        }

        fun updateCopyIcon(item: CaptionItem, animate: Boolean) {
            val isCopied = item.id == copiedId
            binding.btnCopyCaption.setImageResource(
                if (isCopied) R.drawable.ic_check_done else R.drawable.ic_copy
            )
            if (animate) {
                binding.btnCopyCaption.scaleX = 0.78f
                binding.btnCopyCaption.scaleY = 0.78f
                binding.btnCopyCaption.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .setDuration(220L)
                    .setInterpolator(OvershootInterpolator(1.5f))
                    .start()
            }
        }
    }

    companion object {
        private const val PAYLOAD_COPY = "payload_copy"

        private val DiffCallback = object : DiffUtil.ItemCallback<CaptionItem>() {
            override fun areItemsTheSame(oldItem: CaptionItem, newItem: CaptionItem): Boolean {
                return oldItem.id == newItem.id
            }

            override fun areContentsTheSame(oldItem: CaptionItem, newItem: CaptionItem): Boolean {
                return oldItem == newItem
            }
        }
    }
}
