package io.github.wa_ys.isolandis

import java.net.URI

object ProfileImport {
    data class Entry(val name:String,val urls:MutableList<String>)
    private val separators=Regex("""[\s,;|"'<>]+""")
    private val host=Regex("""(?:[a-z0-9-]+\.)+[a-z]{2,}""",RegexOption.IGNORE_CASE)
    fun normalize(raw:String):String?=runCatching {
        val u=URI(if(raw.contains("://"))raw else "https://$raw")
        require(u.scheme.lowercase() in setOf("http","https") && u.userInfo==null && host.matches(u.host) && u.port<=65535)
        "https://"+u.rawAuthority.lowercase()+u.rawPath.orEmpty().let {if(it=="/")"" else it}
    }.getOrNull()
    fun parse(text:String):List<Entry>{
        val result=mutableListOf<Entry>()
        var heading=""
        var current:Entry?=null
        for(raw in text.lineSequence()){
            val line=raw.trim().removeSuffix("\\").replace("\\:",":").replace("\\.",".").trim().trim('"','\'').trim()
            if(line.isBlank()){heading="";current=null;continue}
            val urls=line.split(separators).mapNotNull {normalize(it)}
            if(urls.isEmpty()){
                if(line.none {it in "/\\@<>"}){
                    heading=line.removeSuffix(":").trim().take(64)
                    current=null
                }
                continue
            }
            if(heading.isEmpty())urls.forEach {result.add(Entry("",mutableListOf(it)))}
            else{
                val row=current?:Entry(heading,mutableListOf()).also {current=it;result.add(it)}
                row.urls.addAll(urls)
            }
        }
        return result
    }
}
