package com.faria2177.sysmate

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.text.TextUtils
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlin.math.roundToInt

const val PREFS = "sysmate"

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun Context.size(bytes: Long): String = Formatter.formatFileSize(this, bytes)

fun Context.tryStart(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: Exception) {
        toast("Not available on this device")
    }
}

fun Context.vbox(pad: Int = 16): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
}

fun Context.hbox(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun Context.text(s: CharSequence, sp: Float = 15f, bold: Boolean = false): TextView =
    TextView(this).apply {
        text = s
        textSize = sp
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(3), 0, dp(3))
    }

fun Context.btn(label: String, onClick: () -> Unit): MaterialButton = MaterialButton(this).apply {
    text = label
    isAllCaps = false
    setOnClickListener { onClick() }
}

/** Small button for crowded rows. */
fun Context.sbtn(label: String, onClick: () -> Unit): MaterialButton = btn(label, onClick).apply {
    textSize = 12f
    setPadding(dp(4), 0, dp(4), 0)
}

fun Context.card(vararg children: View): MaterialCardView = MaterialCardView(this).apply {
    radius = dp(16).toFloat()
    cardElevation = dp(2).toFloat()
    useCompatPadding = true
    val inner = vbox(14)
    children.forEach { inner.addView(it) }
    addView(inner)
}

/** Horizontal row where every child gets the same width. */
fun Context.row(vararg children: View): LinearLayout = hbox().apply {
    children.forEach {
        addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(2); marginEnd = dp(2)
        })
    }
}

/** Label + progress bar used on the dashboard. */
class Meter(ctx: Context, private val name: String) : LinearLayout(ctx) {
    private val label = ctx.text(name, 14f)
    private val bar = LinearProgressIndicator(ctx).apply {
        max = 100
        trackThickness = ctx.dp(8)
        trackCornerRadius = ctx.dp(4)
    }

    init {
        orientation = VERTICAL
        setPadding(0, ctx.dp(4), 0, ctx.dp(6))
        addView(label)
        addView(bar)
    }

    fun set(percent: Int, detail: String) {
        label.text = "$name  •  $detail"
        bar.setProgressCompat(percent.coerceIn(0, 100), true)
    }
}

/** One list row: icon, title, subtitle, checkbox. */
class Row(ctx: Context) : LinearLayout(ctx) {
    val icon = ImageView(ctx)
    val title = TextView(ctx)
    val sub = TextView(ctx)
    val check = CheckBox(ctx)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(8), ctx.dp(8))
        layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        addView(icon, LayoutParams(ctx.dp(40), ctx.dp(40)))
        val col = LinearLayout(ctx).apply {
            orientation = VERTICAL
            setPadding(ctx.dp(12), 0, ctx.dp(4), 0)
        }
        title.textSize = 15f
        title.setTypeface(title.typeface, Typeface.BOLD)
        title.maxLines = 1
        title.ellipsize = TextUtils.TruncateAt.END
        sub.textSize = 12f
        sub.alpha = 0.7f
        sub.maxLines = 2
        col.addView(title)
        col.addView(sub)
        addView(col, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(check)
        val tv = TypedValue()
        ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        setBackgroundResource(tv.resourceId)
    }
}

class RowAdapter<T>(
    var items: List<T>,
    private val bind: (Row, T) -> Unit,
    private val onClick: (T) -> Unit,
    private val onLongClick: ((T) -> Unit)? = null
) : RecyclerView.Adapter<RowAdapter.VH>() {

    class VH(val row: Row) : RecyclerView.ViewHolder(row)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(Row(parent.context))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.row.check.setOnCheckedChangeListener(null)
        bind(holder.row, item)
        holder.row.setOnClickListener { onClick(item) }
        holder.row.setOnLongClickListener {
            onLongClick?.invoke(item)
            onLongClick != null
        }
    }

    @Suppress("NotifyDataSetChanged")
    fun update(list: List<T>) {
        items = list
        notifyDataSetChanged()
    }
}
