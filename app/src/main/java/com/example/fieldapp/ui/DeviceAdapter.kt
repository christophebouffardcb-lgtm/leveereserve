package com.example.fieldapp.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.fieldapp.data.Appareil
import com.example.fieldapp.data.ReserveStatus
import com.example.fieldapp.databinding.ItemDeviceBinding

class DeviceAdapter(
    private val onStatusChange: (Appareil, ReserveStatus) -> Unit
) : ListAdapter<Appareil, DeviceAdapter.Holder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemDeviceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val binding: ItemDeviceBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(a: Appareil) {
            binding.tvNom.text = a.nom
            binding.tvAdresse.text = a.adresse
            binding.tvStatut.text = a.reserveStatus.label
            binding.btnFait.setOnClickListener { onStatusChange(a, ReserveStatus.FAIT) }
            binding.btnNonFait.setOnClickListener { onStatusChange(a, ReserveStatus.NON_FAIT) }
            binding.btnDevis.setOnClickListener { onStatusChange(a, ReserveStatus.DEVIS) }
        }
    }

    companion object {
        val DIFF = object : DiffUtil.ItemCallback<Appareil>() {
            override fun areItemsTheSame(old: Appareil, new: Appareil) = old.id == new.id
            override fun areContentsTheSame(old: Appareil, new: Appareil) = old == new
        }
    }
}
