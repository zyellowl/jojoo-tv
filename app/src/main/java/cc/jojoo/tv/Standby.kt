package cc.jojoo.tv

import android.content.Context
import android.graphics.*
import android.view.View
import dev.aquiles.airplayandroidtv.R
import kotlin.math.min

/** All coordinates use a 960 × 540 TV-safe design grid. */
@androidx.media3.common.util.UnstableApi
class Standby(context: Context, private val mirror: Boolean = false) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var address = ""
        set(value) { if (value != field) { field = value; invalidate() } }
    var problem = ""
        set(value) { field = value; invalidate() }
    private val logo = context.getDrawable(R.drawable.icon)!!
    private fun ink(rgb: String) { p.shader = null; p.color = Color.parseColor("#$rgb"); p.style = Paint.Style.FILL }
    private fun Canvas.label(s: String,x: Int,y: Int,size: Int,color: String,bold: Boolean = false) {
        ink(color)
        p.typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif",Typeface.NORMAL)
        p.textSize = size.toFloat()
        drawText(s,x.toFloat(),y.toFloat(),p)
    }
    private fun Canvas.box(x: Int,y: Int,w: Int,h: Int,r: Int,color: String) {
        ink(color)
        drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
    }
    private fun Canvas.landscape(x: Float,y: Float,scale: Float,phone: Boolean) {
        save()
        translate(x,y)
        scale(scale,scale)
        val bounds = RectF(0f,0f,300f,176f)
        box(-5,-5,310,186,16,"9CC7D3")
        box(-3,-3,306,182,14,"12212C")
        clipPath(Path().apply { addRoundRect(bounds,11f,11f,Path.Direction.CW) })
        p.shader = LinearGradient(0f,0f,0f,150f,intArrayOf(0xff437d9a.toInt(),0xff80d6cc.toInt(),0xffffd6a0.toInt()),null,Shader.TileMode.CLAMP)
        drawRect(bounds,p)
        ink("FFF1C4"); drawCircle(197f,82f,32f,p)
        ink("478597")
        drawPath(Path().apply {
            moveTo(0f,75f); cubicTo(75f,70f,120f,125f,220f,100f)
            lineTo(300f,87f); lineTo(300f,176f); lineTo(0f,176f); close()
        },p)
        ink("1A536A")
        drawPath(Path().apply {
            moveTo(0f,129f); cubicTo(95f,175f,170f,92f,300f,65f)
            lineTo(300f,176f); lineTo(0f,176f); close()
        },p)
        ink("103949")
        drawPath(Path().apply {
            moveTo(0f,110f); cubicTo(92f,89f,158f,192f,300f,125f)
            lineTo(300f,176f); lineTo(0f,176f); close()
        },p)
        if (!phone) {
            ink("C0FFFFFF")
            drawCircle(40f,111f,3f,p)
            p.strokeCap = Paint.Cap.ROUND
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3.5f
            for (r in listOf(13f,23f,33f)) drawArc(40f-r,111f-r,40f+r,111f+r,274f,82f,false,p)
        }
        restore()
    }
    override fun onDraw(c: Canvas) = with(c) {
        drawColor(Color.rgb(8,19,29))
        val s = min(width/960f,height/540f)
        translate((width-960*s)/2,(height-540*s)/2)
        scale(s,s)
        p.shader = RadialGradient(713f,262f,441f,0xff194b58.toInt(),0xff08131d.toInt(),Shader.TileMode.CLAMP)
        drawRect(0f,0f,960f,540f,p)
        ink("17346C78")
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f
        for (r in 173..375 step 47) drawCircle(709f,252f,r.toFloat(),p)
        logo.setBounds(58,42,98,82); logo.draw(this)
        label("jojoo",108,71,27,"F2F8FA",true)
        val ready = address.isNotEmpty() && problem.isEmpty()
        val status = when { problem.isNotEmpty() -> problem; ready -> "等待连接"; else -> "正在连接网络" }
        val left = 893 - status.length * 16
        ink(if (ready) "6FE3BE" else "FFCE86"); drawCircle(left-14f,61f,4f,p)
        label(status,left,67,16,"CEE1E6")
        label(if (mirror) "屏幕镜像     /     AirPlay" else "视频投屏     /     DLNA",60,165,16,"77DDCA",true)
        label("选择  jojoo",58,234,49,"F4F8FA",true)
        label("手机和电视连上同一个网络",60,290,21,"C1D4DB")
        label(if (mirror) "在控制中心打开「屏幕镜像」" else "点视频右上角的「TV」投屏按钮",60,325,21,"C1D4DB")
        box(60,375,212,48,24,"C3F5E5")
        box(77,388,35,22,6,"163639")
        label(if (mirror) "返回" else "OK",if (mirror) 82 else 86,404,13,"D7F8ED",true)
        label(if (mirror) "切回视频投屏" else "切换屏幕镜像",124,406,18,"103333",true)
        box(639,354,158,5,3,"7096A1")
        landscape(550f,150f,1.12f,false)
        box(491,261,105,176,16,"061825")
        box(489,258,105,176,16,"AECDCD")
        box(492,261,99,170,14,"102A37")
        box(526,268,31,4,2,"436674")
        landscape(497f,293f,0.296f,true)
        box(504,355,73,3,2,"456270"); box(504,355,38,3,2,"88DFCE")
        ink("D4F8ED")
        drawPath(Path().apply { moveTo(536f,375f); lineTo(536f,392f); lineTo(549f,383.5f); close() },p)
        box(526,421,31,3,2,"6D969B")
        label(if (address.isEmpty()) "检查电视的 Wi-Fi 或网线" else address,60,490,15,"8DA9B6")
        if (!mirror) {
            val mode = when {
                !ReceiverService.enabled(context) -> "仅前台接收"
                android.os.Build.VERSION.SDK_INT >= 29 && !android.provider.Settings.canDrawOverlays(context) -> "待命中 · 需要授权自动显示"
                else -> "开机自启 · 后台待命"
            }
            label("↓   设置      $mode",60,456,15,"97DAC9")
        }
        label("v" + dev.aquiles.airplayandroidtv.BuildConfig.VERSION_NAME,850,490,15,"8DA9B6")
    }
}
