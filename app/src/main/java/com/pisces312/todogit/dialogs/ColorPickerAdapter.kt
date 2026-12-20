package com.pisces312.todogit.dialogs

import android.app.Activity
import android.view.ViewGroup
import android.widget.Toast
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.pisces312.todogit.R
import com.pisces312.todogit.billing.Inventory
import com.pisces312.todogit.databinding.DialogIconPickerCellBinding
import com.pisces312.todogit.dialogs.ColorPalettePicker.Pickable
import com.pisces312.todogit.extensions.Context.toast
import com.pisces312.todogit.resources.getString
import todogit.kmp.generated.resources.Res
import todogit.kmp.generated.resources.subscription_required

class ColorPickerAdapter(
    private val activity: Activity,
    private val inventory: Inventory,
    private val scope: CoroutineScope,
    private val onSelected: (Int) -> Unit
) : ListAdapter<Pickable, IconPickerHolder>(DiffCallback()) {

    enum class Palette {
        COLORS,
        LAUNCHERS,
        WIDGET
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        IconPickerHolder(
            activity,
            DialogIconPickerCellBinding.inflate(activity.layoutInflater, parent, false),
            onSelected
        ) {
            scope.launch {
                activity.toast(
                    getString(Res.string.subscription_required),
                    Toast.LENGTH_SHORT
                )
            }
        }

    override fun onBindViewHolder(holder: IconPickerHolder, position: Int) {
        val pickable = getItem(position)
        val available = inventory.purchasedThemes() || pickable.isFree
        holder.bind(
            position,
            if (available) R.drawable.color_picker else R.drawable.ic_outline_vpn_key_24px,
            pickable.pickerColor,
            1f,
            available
        )
    }

    private class DiffCallback : DiffUtil.ItemCallback<Pickable>() {
        override fun areItemsTheSame(oldItem: Pickable, newItem: Pickable): Boolean =
                oldItem == newItem

        override fun areContentsTheSame(oldItem: Pickable, newItem: Pickable): Boolean = true
    }
}