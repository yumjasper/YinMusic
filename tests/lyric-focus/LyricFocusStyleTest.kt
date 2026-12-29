package io.github.zennmn.lyrickt

import kotlin.math.abs
import kotlin.math.pow

private var passed = 0
private fun expect(v: Boolean, label: String) {
    check(v) { label }; println("PASS $label"); passed++
}
private fun near(a: Float, b: Float) = abs(a-b) < .001f
private fun luminance(c: Int): Double {
    fun f(v: Int): Double { val x=v/255.0; return if(x<=.04045) x/12.92 else ((x+.055)/1.055).pow(2.4) }
    return .2126*f((c ushr 16) and 255)+.7152*f((c ushr 8) and 255)+.0722*f(c and 255)
}
private fun contrast(a:Int,b:Int):Double {
    val x=luminance(a);val y=luminance(b);return (maxOf(x,y)+.05)/(minOf(x,y)+.05)
}
fun main() {
    val night=LyricFocusStyle.forForeground(null)
    val day=LyricFocusStyle.forForeground(0xff222222.toInt())
    expect(night.legacyTint==null && day.legacyTint==0xff222222.toInt(), "host base tint retained")
    expect(contrast(night.accent,0xff203244.toInt())>=4.5 && contrast(night.lit,0xff203244.toInt())>=4.5,
        "bright progress readable on representative blue-grey background")
    expect(contrast(day.accent,0xfff4f4f4.toInt())>=4.5 && contrast(day.lit,0xfff4f4f4.toInt())>=4.5,
        "dark progress readable on representative light background")
    expect(LyricFocusStyle.UPCOMING_ALPHA > 51 && LyricFocusStyle.UPCOMING_ALPHA < 255,"unsung is more legible but not fully sung")
    fun scale(px:Float, right:Float, bottom:Float, maxX:Float, maxY:Float)=
        LyricFocusStyle.fitScale(px,10f,px+10f,right,10f,bottom,0f,maxX,10f,maxY)
    expect(near(scale(20f,250f,75f,648f,90f),1.12f),"short row expands twelve percent")
    val tight=scale(20f,630f,75f,648f,90f)
    expect(tight in 1f..1.12f && 20f+(630f-20f)*tight<=648.01f,"long row fits width without rewrap")
    val long=scale(20f,250f,200f,648f,215f)
    expect(long in 1f..1.12f && 10f+(200f-10f)*long<=215.01f,"multiline/translation fits unchanged slot")
    val rtl=LyricFocusStyle.fitScale(628f,10f,5f,618f,10f,80f,0f,648f,10f,95f)
    expect(628f+(5f-628f)*rtl>=-.01f && rtl<=1.12f,"RTL row anchored to original right edge")
    expect(near(scale(20f,648f,75f,648f,90f),1f),"zero width headroom does not clip or shrink below original")
    val pivotLeft = LyricFocusStyle.readingColumnPivot(608f,704f,false)
    val pivotRight = LyricFocusStyle.readingColumnPivot(608f,704f,true)
    expect(near(pivotLeft,608f), "car LTR emphasis remains at content edge")
    expect(near(pivotRight,1312f), "car RTL / right duet emphasis remains at opposite content edge")
    val a = LyricFocusStyle.fitScale(pivotLeft,10f,609f,956f,10f,50f,0f,1920f,10f,70f)
    expect(near(a,1.12f) && near(pivotLeft+(609f-pivotLeft)*a,609.12f),
        "same twelve-percent short emphasis with no inherited gutter scaling")
    fun safe(center:Float,row:Float)=LyricFocusStyle.visibleGroupTop(center,row,1080f,260f,748f)
    expect(near(safe(302.5f,71f),267f), "short current row keeps original exact anchor")
    expect(near(safe(302.5f,277f),260f), "real long translation group clears header")
    expect(near(safe(730f,277f),471f), "long group clears transport controls at low anchor")
    expect(near(safe(302.5f,900f),260f), "oversized group begins in safe area for original browsing")
    expect(near(safe(400f,124f),338f), "normal two-line row still keeps requested center when safe")
    val t=LyricSweepTrack.compile(listOf(LyricSweepTrack.Word(1000,2000,listOf(40f,40f)),
        LyricSweepTrack.Word(2500,3500,listOf(90f))))!!
    expect(t.sample(0).distance==0f,"before line no fictitious progress")
    expect(near(t.sample(1500).distance,40f),"two synthetic syllables midpoint")
    expect(near(t.sample(2200).distance,80f),"word gap holds actual progress")
    expect(near(t.sample(3500).distance,170f),"end of real timed spans")
    val band=LyricSweepBand(0f,0f,10f,1f)
    expect(band.center(t.sample(1500)) < band.center(t.sample(3000)),"same feather and cursor remain monotonic")
    val inactive=LyricSweepPalette(0f,false)
    expect(inactive.dark==51 && inactive.bright==51,"noncurrent original resting contrast untouched")
    val line=LyricSweepPalette(1f,false,true)
    expect(line.bright==line.dark,"line timed solid emphasis has no invented timing")
    println("$passed focus checks passed")
}
