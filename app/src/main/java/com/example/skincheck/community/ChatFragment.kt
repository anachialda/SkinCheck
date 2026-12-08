package com.example.skincheck.community

import android.os.Bundle
import android.text.InputFilter
import android.text.format.DateFormat
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.skincheck.MainActivity
import com.example.skincheck.R
import com.example.skincheck.data.ChatMessage
import com.example.skincheck.data.ChatRepository
import com.example.skincheck.data.ProductRepository
import com.example.skincheck.data.OpenBeautyFacts
import com.example.skincheck.data.Session
import com.example.skincheck.data.SharedProduct
import java.io.IOException
import org.json.JSONException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.skincheck.products.ProductFragment
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import java.util.Date

class ChatFragment : Fragment(R.layout.fragment_chat) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val otherId = requireArguments().getLong(ARG_FRIEND)
        val model = ViewModelProvider(this)[ChatViewModel::class.java]
        val toolbar = view.findViewById<MaterialToolbar>(R.id.chat_toolbar)
        val list = view.findViewById<RecyclerView>(R.id.chat_messages)
        val composer = view.findViewById<View>(R.id.chat_composer)
        val input = view.findViewById<TextInputEditText>(R.id.chat_input)
        val send = view.findViewById<MaterialButton>(R.id.chat_send)
        val empty = view.findViewById<TextView>(R.id.chat_empty)
        val loading = view.findViewById<View>(R.id.chat_loading)
        val products = ProductRepository(requireContext())
        val messages = MessageAdapter { product ->
            val userId = Session.userId(requireContext())
            viewLifecycleOwner.lifecycleScope.launch {
                val id = withContext(Dispatchers.IO) {
                    products.findSharedProduct(product.key) ?: userId?.let { importSharedProduct(products, it, product) }
                }
                if (id == null) Snackbar.make(view, R.string.shared_product_unavailable, Snackbar.LENGTH_LONG).show()
                else (requireActivity() as MainActivity).open(ProductFragment.newInstance(id))
            }
        }

        requireActivity().findViewById<View>(R.id.bottom_nav).isVisible = false
        ViewCompat.setOnApplyWindowInsetsListener(view) { root, insets ->
            val bottom = insets.getInsets(
                WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.systemBars()
            ).bottom
            root.updatePadding(bottom = bottom)
            insets
        }
        ViewCompat.requestApplyInsets(view)
        toolbar.setNavigationOnClickListener { parentFragmentManager.popBackStack() }

        list.layoutManager = LinearLayoutManager(requireContext()).apply { stackFromEnd = true }
        list.adapter = messages
        input.filters = arrayOf(InputFilter.LengthFilter(ChatRepository.MAX_MESSAGE_LENGTH))
        input.doAfterTextChanged { text ->
            val state = model.state.value
            send.isEnabled = !text.isNullOrBlank() && state?.busy == false && state.conversation != null
        }
        send.setOnClickListener { model.send(otherId, input.text.toString()) }
        model.state.observe(viewLifecycleOwner) { state ->
            val chat = state.conversation
            loading.isVisible = chat == null && !state.loadFailed
            composer.isVisible = chat != null
            empty.isVisible = state.loadFailed || chat?.messages?.isEmpty() == true
            empty.setText(if (state.loadFailed) R.string.chat_unavailable else R.string.chat_empty)
            send.isEnabled = !state.busy && chat != null && !input.text.isNullOrBlank()
            if (chat != null) {
                toolbar.title = chat.username
                if (messages.currentList != chat.messages) {
                    messages.submitList(chat.messages) {
                        if (messages.itemCount > 0) list.scrollToPosition(messages.itemCount - 1)
                    }
                }
            }
            if (state.sentText != null && input.text.toString() == state.sentText) input.text?.clear()
            if (state.sendFailed) Snackbar.make(view, R.string.chat_send_failed, Snackbar.LENGTH_SHORT).show()
            if (state.sentText != null || state.sendFailed) model.consumeSendResult()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    model.poll(otherId)
                    delay(4_000)
                }
            }
        }
    }

    private fun importSharedProduct(products: ProductRepository, userId: Long, shared: SharedProduct): Long? {
        val code = OpenBeautyFacts.barcode(shared.key) ?: return null
        val found = try {
            OpenBeautyFacts.find(code)
        } catch (_: IOException) {
            null
        } catch (_: JSONException) {
            null
        }
        if (found != null && found.ingredients.isNotBlank()) {
            return products.saveScan(
                userId, found.copy(name = found.name.ifBlank { shared.name }), manual = false, recordHistory = false
            )
        }
        return null
    }

    override fun onDestroyView() {
        activity?.findViewById<View>(R.id.bottom_nav)?.isVisible = true
        super.onDestroyView()
    }

    private class MessageAdapter(private val openProduct: (SharedProduct) -> Unit) : ListAdapter<ChatMessage, MessageHolder>(
        object : DiffUtil.ItemCallback<ChatMessage>() {
            override fun areItemsTheSame(old: ChatMessage, new: ChatMessage) = old.id == new.id
            override fun areContentsTheSame(old: ChatMessage, new: ChatMessage) = old == new
        }
    ) {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageHolder =
            MessageHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_chat_message, parent, false))

        override fun onBindViewHolder(holder: MessageHolder, position: Int) = holder.bind(getItem(position), openProduct)
    }

    private class MessageHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val bubble = view.findViewById<View>(R.id.chat_bubble)
        private val body = view.findViewById<TextView>(R.id.chat_body)
        private val card = view.findViewById<View>(R.id.chat_shared_product)
        private val productName = view.findViewById<TextView>(R.id.chat_product_name)
        private val productBrand = view.findViewById<TextView>(R.id.chat_product_brand)
        private val time = view.findViewById<TextView>(R.id.chat_time)
        private val timeFormat = DateFormat.getTimeFormat(view.context)

        fun bind(message: ChatMessage, openProduct: (SharedProduct) -> Unit) {
            val params = bubble.layoutParams as FrameLayout.LayoutParams
            params.gravity = if (message.sentByMe) Gravity.END else Gravity.START
            bubble.layoutParams = params
            bubble.setBackgroundResource(
                if (message.sentByMe) R.drawable.bg_chat_outgoing else R.drawable.bg_chat_incoming
            )
            val product = message.product
            body.text = message.text
            body.isVisible = product == null
            card.isVisible = product != null
            if (product != null) {
                productName.text = product.name
                productBrand.text = product.brand
                productBrand.isVisible = product.brand.isNotBlank()
                card.contentDescription = card.context.getString(R.string.chat_open_named_product, product.name)
                card.setOnClickListener { openProduct(product) }
            } else {
                card.setOnClickListener(null)
            }
            time.text = timeFormat.format(Date(message.timestamp))
        }
    }

    companion object {
        private const val ARG_FRIEND = "friend"

        fun newInstance(friendId: Long) = ChatFragment().apply {
            arguments = Bundle().apply { putLong(ARG_FRIEND, friendId) }
        }
    }
}
