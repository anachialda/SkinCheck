package com.example.skincheck.community

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.example.skincheck.MainActivity
import com.example.skincheck.R
import com.example.skincheck.data.CommunityPerson
import com.example.skincheck.data.FriendAction
import com.example.skincheck.data.FriendStatus
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText

class CommunityFragment : Fragment(R.layout.fragment_community) {
    private lateinit var model: CommunityViewModel

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        model = ViewModelProvider(this)[CommunityViewModel::class.java]

        val tabs = mapOf(
            CommunitySection.FRIENDS to view.findViewById<MaterialButton>(R.id.community_tab_friends),
            CommunitySection.REQUESTS to view.findViewById<MaterialButton>(R.id.community_tab_requests),
            CommunitySection.DISCOVER to view.findViewById<MaterialButton>(R.id.community_tab_discover)
        )
        val searchBox = view.findViewById<View>(R.id.community_search_box)
        val search = view.findViewById<TextInputEditText>(R.id.community_search)
        tabs.forEach { (section, button) ->
            button.setOnClickListener {
                if (section != CommunitySection.DISCOVER) {
                    search.clearFocus()
                    ViewCompat.getWindowInsetsController(view)?.hide(WindowInsetsCompat.Type.ime())
                }
                model.select(section)
            }
        }
        search.doAfterTextChanged { model.search(it?.toString().orEmpty()) }
        search.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            search.clearFocus()
            ViewCompat.getWindowInsetsController(view)?.hide(WindowInsetsCompat.Type.ime())
            true
        }

        val demo = view.findViewById<MaterialButton>(R.id.community_demo)
        demo.setOnClickListener {
            demo.isEnabled = false
            model.addDemoFriends()
        }
        model.demoResult.observe(viewLifecycleOwner) { added ->
            if (added == null) return@observe
            demo.isEnabled = true
            Snackbar.make(
                view, if (added) R.string.chat_demo_loaded else R.string.error_generic, Snackbar.LENGTH_SHORT
            ).show()
            model.consumeDemoResult()
        }

        model.state.observe(viewLifecycleOwner) { state ->
            tabs.forEach { (section, button) -> button.isSelected = section == state.section }
            tabs.getValue(CommunitySection.REQUESTS).setText(
                if (state.incoming == 0) getString(R.string.community_requests_tab)
                else getString(R.string.community_requests_count, state.incoming)
            )
            searchBox.isVisible = state.section == CommunitySection.DISCOVER
            demo.isVisible = model.demoAvailable && state.section == CommunitySection.FRIENDS
            render(view, state)
        }

        model.result.observe(viewLifecycleOwner) { result ->
            if (result == null) return@observe
            val (action, changed) = result
            val message = if (changed) when (action) {
                FriendAction.SEND -> R.string.community_sent
                FriendAction.ACCEPT -> R.string.community_accepted
                FriendAction.DECLINE -> R.string.community_declined
                FriendAction.CANCEL -> R.string.community_cancelled
                FriendAction.REMOVE -> R.string.community_removed
            } else R.string.community_action_error
            Snackbar.make(view, message, Snackbar.LENGTH_SHORT).show()
            model.consumeResult()
        }
        model.refresh()
    }

    private fun render(view: View, state: CommunityState) {
        val people = state.people
        val count = view.findViewById<TextView>(R.id.community_friend_count)
        count.isVisible = people != null
        count.text = resources.getQuantityString(R.plurals.community_friend_count, state.friends, state.friends)
        view.findViewById<View>(R.id.community_loading).isVisible = people == null && !state.loadFailed
        view.findViewById<View>(R.id.community_device_note).isVisible = state.section == CommunitySection.DISCOVER

        val empty = view.findViewById<View>(R.id.community_empty)
        empty.isVisible = state.loadFailed || people?.isEmpty() == true
        if (empty.isVisible) renderEmpty(view, state)

        val list = view.findViewById<LinearLayout>(R.id.community_people)
        val visible = people.orEmpty()
        if (list.tag != visible) {
            list.removeAllViews()
            visible.forEach { person -> list.addView(personRow(list, person)) }
            list.tag = visible
        }
    }

    private fun renderEmpty(view: View, state: CommunityState) {
        val title = view.findViewById<TextView>(R.id.community_empty_title)
        val message = view.findViewById<TextView>(R.id.community_empty_message)
        val action = view.findViewById<MaterialButton>(R.id.community_empty_action)
        action.isVisible = state.loadFailed || state.section == CommunitySection.FRIENDS
        when {
            state.loadFailed -> {
                title.setText(R.string.community_load_failed)
                message.setText(R.string.community_load_failed_detail)
                action.setText(R.string.community_retry)
                action.setOnClickListener { model.refresh() }
            }
            state.section == CommunitySection.FRIENDS -> {
                title.setText(R.string.community_friends_empty)
                message.setText(R.string.community_friends_empty_detail)
                action.setText(R.string.community_discover_action)
                action.setOnClickListener { model.select(CommunitySection.DISCOVER) }
            }
            state.section == CommunitySection.REQUESTS -> {
                title.setText(R.string.community_requests_empty)
                message.setText(R.string.community_requests_empty_detail)
            }
            else -> {
                title.setText(R.string.community_discover_empty)
                message.setText(
                    if (state.hasQuery) R.string.community_search_empty_detail
                    else R.string.community_discover_empty_detail
                )
            }
        }
    }

    private fun personRow(parent: LinearLayout, person: CommunityPerson): View {
        val row = layoutInflater.inflate(R.layout.item_community_person, parent, false)
        val avatar = row.findViewById<TextView>(R.id.community_person_avatar)
        avatar.text = String(Character.toChars(person.username.codePointAt(0))).uppercase()
        row.findViewById<TextView>(R.id.community_person_name).text = person.username

        val status = row.findViewById<TextView>(R.id.community_person_status)
        val primary = row.findViewById<MaterialButton>(R.id.community_person_primary)
        val secondary = row.findViewById<MaterialButton>(R.id.community_person_secondary)
        when (person.status) {
            FriendStatus.NONE -> bindAction(primary, R.string.community_send, person, FriendAction.SEND)
            FriendStatus.INCOMING -> {
                status.setText(R.string.community_incoming)
                bindAction(primary, R.string.community_accept, person, FriendAction.ACCEPT)
                bindAction(secondary, R.string.community_decline, person, FriendAction.DECLINE)
            }
            FriendStatus.OUTGOING -> {
                status.setText(R.string.community_outgoing)
                bindAction(secondary, R.string.community_cancel_request, person, FriendAction.CANCEL)
            }
            FriendStatus.FRIEND -> {
                status.setText(R.string.community_connected)
                primary.isVisible = true
                primary.setText(R.string.chat_open)
                primary.contentDescription = getString(
                    R.string.community_person_action, getString(R.string.chat_open), person.username
                )
                primary.setOnClickListener {
                    (requireActivity() as MainActivity).open(ChatFragment.newInstance(person.id))
                }
                bindAction(secondary, R.string.community_remove, person, FriendAction.REMOVE)
            }
        }
        status.isVisible = person.status != FriendStatus.NONE
        return row
    }

    private fun bindAction(button: MaterialButton, label: Int, person: CommunityPerson, action: FriendAction) {
        button.isVisible = true
        button.setText(label)
        button.contentDescription = getString(R.string.community_person_action, getString(label), person.username)
        button.setOnClickListener {
            if (action == FriendAction.REMOVE) {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.community_remove)
                    .setMessage(getString(R.string.community_remove_confirm, person.username))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.community_remove) { _, _ -> model.apply(person, action) }
                    .show()
            } else {
                model.apply(person, action)
            }
        }
    }
}
