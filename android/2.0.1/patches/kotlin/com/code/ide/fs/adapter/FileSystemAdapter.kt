package com.code.ide.fs.adapter

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.TextView
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.R
import com.code.ide.storage.FileSystems

/** Lista systemów plików w szufladzie (Spinner): ikona + nazwa. Okno Otwórz/Zapisz używa FileSystemChooser. */
class FileSystemAdapter(context: Context, resource: Int, textViewResourceId: Int, objects: Array<FileSystem>) :
    ArrayAdapter<FileSystem>(context, resource, textViewResourceId, objects) {

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
        bind(super.getView(position, convertView, parent), position)

    override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
        bind(super.getDropDownView(position, convertView, parent), position)

    private fun bind(view: View, position: Int): View {
        val fs = getItem(position) ?: return view
        view.findViewById<ImageView>(R.id.icon1)?.setImageResource(fs.getIcon())
        view.findViewById<TextView>(R.id.text1)?.text = FileSystems.label(context, fs)
        return view
    }
}
