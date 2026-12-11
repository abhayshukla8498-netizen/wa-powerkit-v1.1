package com.example.deleted

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.databinding.ItemDeletedMessageBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeletedMessageAdapter(
    private val onCopyClick: (SavedChatMessage) -> Unit,
    private val onDeleteClick: (SavedChatMessage) -> Unit
) : ListAdapter<SavedChatMessage, DeletedMessageAdapter.MessageViewHolder>(DiffCallback) {

    private var lastCopiedId: Long = -1L

    fun markCopied(id: Long) {
        val prevId = lastCopiedId
        lastCopiedId = id
        currentList.forEachIndexed { index, item ->
            if (item.id == prevId || item.id == id) {
                notifyItemChanged(index)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageViewHolder {
        val binding = ItemDeletedMessageBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return MessageViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MessageViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class MessageViewHolder(
        private val binding: ItemDeletedMessageBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: SavedChatMessage) {
            val ctx = binding.root.context
            binding.tvSenderName.text = item.sender
            binding.tvMessageText.text = item.message

            val isBusiness = item.sourcePackage == WhatsAppNotificationListenerService.PKG_WHATSAPP_BUSINESS
            binding.tvSourceBadge.text = ctx.getString(
                if (isBusiness) R.string.deleted_badge_business else R.string.deleted_badge_whatsapp
            )
            binding.tvTimestamp.text = formatTimestamp(item.timestamp)

            val isCopied = item.id == lastCopiedId
            binding.btnCopyMessage.setImageResource(
                if (isCopied) R.drawable.ic_check_done else R.drawable.ic_copy
            )

            binding.btnCopyMessage.setOnClickListener {
                onCopyClick(item)
            }
            binding.btnDeleteMessage.setOnClickListener {
                onDeleteClick(item)
            }
        }
    }

    private fun formatTimestamp(timestamp: Long): String {
        val date = Date(timestamp)
        return if (DateUtils.isToday(timestamp)) {
            "Today, " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
        } else {
            SimpleDateFormat("dd MMM, h:mm a", Locale.getDefault()).format(date)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<SavedChatMessage>() {
        override fun areItemsTheSame(oldItem: SavedChatMessage, newItem: SavedChatMessage): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: SavedChatMessage, newItem: SavedChatMessage): Boolean {
            return oldItem == newItem
        }
    }
}
