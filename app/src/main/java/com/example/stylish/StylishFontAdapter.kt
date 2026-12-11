package com.example.stylish

import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.databinding.ItemStylishFontBinding

class StylishFontAdapter(
    private val onCopyClick: (StylishFontItem) -> Unit,
    private val onWhatsAppClick: (StylishFontItem) -> Unit
) : ListAdapter<StylishFontItem, StylishFontAdapter.FontViewHolder>(DiffCallback) {

    private var lastCopiedId: String? = null

    fun markCopied(itemId: String) {
        val previousId = lastCopiedId
        lastCopiedId = itemId
        if (previousId != null) {
            val prevIndex = currentList.indexOfFirst { it.id == previousId }
            if (prevIndex >= 0) notifyItemChanged(prevIndex, PAYLOAD_COPY_STATE)
        }
        val newIndex = currentList.indexOfFirst { it.id == itemId }
        if (newIndex >= 0) notifyItemChanged(newIndex, PAYLOAD_COPY_STATE)
    }

    fun clearCopiedHighlight(itemId: String) {
        if (lastCopiedId == itemId) {
            lastCopiedId = null
            val index = currentList.indexOfFirst { it.id == itemId }
            if (index >= 0) notifyItemChanged(index, PAYLOAD_COPY_STATE)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FontViewHolder {
        val binding = ItemStylishFontBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return FontViewHolder(binding)
    }

    override fun onBindViewHolder(holder: FontViewHolder, position: Int) {
        holder.bind(getItem(position), animateCopy = false)
    }

    override fun onBindViewHolder(
        holder: FontViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.contains(PAYLOAD_COPY_STATE)) {
            holder.updateCopyIcon(getItem(position), animate = true)
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    inner class FontViewHolder(
        private val binding: ItemStylishFontBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: StylishFontItem, animateCopy: Boolean) {
            val ctx = binding.root.context
            binding.tvStyleName.text = item.styleName
            binding.tvStyledPreview.text = item.styledText
            binding.btnCopyStyle.contentDescription =
                ctx.getString(R.string.stylish_copy_icon_desc, item.styleName)
            binding.btnSendStyleWhatsApp.contentDescription =
                ctx.getString(R.string.stylish_send_wa_icon_desc, item.styleName)

            updateCopyIcon(item, animate = animateCopy)

            binding.btnCopyStyle.setOnClickListener {
                onCopyClick(item)
            }
            binding.btnSendStyleWhatsApp.setOnClickListener {
                onWhatsAppClick(item)
            }
            binding.cardFontItem.setOnClickListener {
                onCopyClick(item)
            }
        }

        fun updateCopyIcon(item: StylishFontItem, animate: Boolean) {
            val isCopied = item.id == lastCopiedId
            binding.btnCopyStyle.setImageResource(
                if (isCopied) R.drawable.ic_check_done else R.drawable.ic_copy
            )
            if (animate) {
                binding.btnCopyStyle.scaleX = 0.78f
                binding.btnCopyStyle.scaleY = 0.78f
                binding.btnCopyStyle.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .setDuration(220L)
                    .setInterpolator(OvershootInterpolator(1.6f))
                    .start()
            } else {
                binding.btnCopyStyle.scaleX = 1.0f
                binding.btnCopyStyle.scaleY = 1.0f
            }
        }
    }

    companion object {
        private const val PAYLOAD_COPY_STATE = "payload_copy_state"

        private val DiffCallback = object : DiffUtil.ItemCallback<StylishFontItem>() {
            override fun areItemsTheSame(oldItem: StylishFontItem, newItem: StylishFontItem): Boolean {
                return oldItem.id == newItem.id
            }

            override fun areContentsTheSame(oldItem: StylishFontItem, newItem: StylishFontItem): Boolean {
                return oldItem == newItem
            }
        }
    }
}
