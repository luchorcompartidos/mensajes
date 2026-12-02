package com.mismensajes.app

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import com.mis.nucleo.Regla
import com.mis.nucleo.Registro
import org.json.JSONArray
import org.json.JSONObject

/** Modo de texto de un envío (se elige en cada envío). */
enum class ModoTexto(val codigo: String, val texto: String) {
    MISMO("M", "Mismo texto para todos"),
    POR_CONTACTO("C", "Un texto por contacto");

    companion object {
        fun de(c: String) = entries.firstOrNull { it.codigo == c } ?: MISMO
    }
}

/** Por dónde se le manda a un contacto (mismos códigos que Recordatorios, sin "Desactivado"). */
enum class ModoEnvio(val codigo: String, val texto: String) {
    WHATSAPP("W", "Solo WhatsApp"),
    SMS("S", "Solo SMS"),
    AMBOS("A", "WhatsApp y SMS");

    val sms get() = this == SMS || this == AMBOS
    val whatsapp get() = this == WHATSAPP || this == AMBOS

    /** Corto, para listas: "WhatsApp", "SMS", "WhatsApp + SMS". */
    val corto get() = when (this) { WHATSAPP -> "WhatsApp"; SMS -> "SMS"; AMBOS -> "WhatsApp + SMS" }

    companion object {
        /** Datos viejos (sin modo) = WhatsApp. "N" (Desactivado en Recordatorios) también pasa a WhatsApp. */
        fun de(c: String?) = entries.firstOrNull { it.codigo == c } ?: WHATSAPP
    }
}

/**
 * Cómo se le manda a un grupo de WhatsApp. WhatsApp no deja a otras apps escribir en un grupo
 * (sin accesibilidad), así que la app abre WhatsApp y el usuario toca "Enviar", como con los contactos.
 */
enum class FormaGrupo(val codigo: String, val texto: String, val corto: String) {
    LINK("L", "Por link: copia el texto y abre el grupo (pegás y enviás)", "Por link"),
    COMPARTIR("C", "Compartir: abre WhatsApp con el texto y elegís el grupo", "Compartir");

    companion object {
        fun de(c: String?) = entries.firstOrNull { it.codigo == c }
    }
}

/**
 * Un destinatario de un envío. [texto] solo se usa en modo "un texto por contacto".
 * [canal]: por dónde se le manda en este envío (arranca con el modo del contacto; se cambia solo para este envío).
 * [enviado]: ya se le mandó por WhatsApp. [smsEnviado]: Android confirmó su SMS.
 * Control de tamaño del SMS (solo para este envío): [smsOk] = se aceptó que se divida ("Enviar igual");
 * [smsTexto] = texto del SMS editado o convertido (con las variables ya reemplazadas; "" = el mismo de WhatsApp).
 * [smsFalla]: motivo de la última falla del SMS ("" = ninguna).
 * [datos]: valores de las variables propias para este destinatario en este envío (columnas extra del CSV
 * de envíos; clave normalizada → valor). Pisan a los del contacto ([Contacto.datos]).
 * [forma]: si es un grupo de WhatsApp, cómo se le manda en este envío ([FormaGrupo.codigo]; "" = la del grupo).
 * [programado]: quedó programado en WhatsApp ("Programa el mensaje", modo [Envio.programarWa]) para la fecha de
 * este envío: WhatsApp lo manda solo, así que no queda pendiente por WhatsApp.
 */
data class Destino(val contactoId: Int, val texto: String = "", val enviado: Boolean = false,
                   val canal: ModoEnvio = ModoEnvio.WHATSAPP, val smsEnviado: Boolean = false,
                   val smsOk: Boolean = false, val smsTexto: String = "", val smsFalla: String = "",
                   val datos: Map<String, String> = emptyMap(), val forma: String = "",
                   val programado: Boolean = false) {
    /** Ya se decidió qué hacer con el tamaño del SMS. */
    val smsDecidido get() = smsOk || smsTexto.isNotBlank()
    val waPendiente get() = canal.whatsapp && !enviado && !programado
    val smsPendiente get() = canal.sms && !smsEnviado
    /** No le falta nada (por ninguno de sus canales). */
    val listo get() = !waPendiente && !smsPendiente
    /** Con las marcas en cero (para una vez nueva de un envío que se repite). */
    fun sinEnviar() = copy(enviado = false, smsEnviado = false, smsFalla = "", programado = false)
}

/** Un envío programado: uno o más contactos, un momento y el texto (común o por contacto). */
data class Envio(
    val id: Int,
    val titulo: String = "",            // opcional, para reconocerlo en la lista
    val modo: ModoTexto = ModoTexto.MISMO,
    val texto: String = "",             // texto común (modo MISMO)
    val destinos: List<Destino> = emptyList(),
    val momento: Long,
    val alarma: Boolean = false,
    val activo: Boolean = true,         // false = ya venció (sonó)
    val cerrado: Boolean = false,       // true = se tocó "Hecho" después de vencer: sale del núcleo
    val pospuestoHasta: Long = 0,
    val whatsapp: String = "",          // con qué WhatsApp se abre: "" = según Ajustes, o WhatsApp.COMUN/BUSINESS/PREGUNTAR
    val regla: Regla = Regla.NINGUNA,   // repetición (misma regla y claves que Recordatorios)
    val ocurrencias: Int = 0,           // veces que ya llegó su fecha (para "terminar después de X veces")
    val origen: Int = 0,                // > 0 = es una vez separada del envío que se repite con ese id
    val autoAbrir: Boolean? = null,     // abrir WhatsApp solo a la hora del envío: null = según Ajustes
    val smsAuto: Boolean = false,       // SMS: false = "Preguntar antes" (botón Enviar SMS), true = "Automático"
    val programarWa: Boolean = false    // modo "Programar en WhatsApp" (ver [ProgramarWa])
) {
    /** Sigue programado y se repite. */
    val repite: Boolean get() = activo && !cerrado && regla.repite

    /** Cuándo vuelve a sonar (la posposición, si hay); 0 = ya no suena. */
    val proxima: Long get() = if (pospuestoHasta > 0) pospuestoHasta else if (activo) momento else 0L

    fun textoPara(d: Destino) = if (modo == ModoTexto.MISMO) texto else d.texto

    /** Destinos a los que todavía no se les envió por WhatsApp (los que van solo por SMS no cuentan). */
    val pendientes: List<Destino> get() = destinos.filter { it.waPendiente }

    /** Destinos con el SMS sin enviar. */
    val pendientesSms: List<Destino> get() = destinos.filter { it.smsPendiente }

    /** Destinos a los que les falta algo (WhatsApp o SMS). */
    val faltan: List<Destino> get() = destinos.filter { !it.listo }

    /** Alguno va por SMS. */
    val usaSms: Boolean get() = destinos.any { it.canal.sms }

    /** Se puede enviar: ya venció (o está pospuesto), no se cerró y queda alguien sin enviar. */
    val paraEnviar: Boolean get() = !cerrado && !activo && faltan.isNotEmpty()

    /** Se puede enviar ya, aunque siga programado ("Enviar ahora"): no se cerró y queda alguien sin enviar. */
    val puedeEnviar: Boolean get() = !cerrado && faltan.isNotEmpty()
}

/** Variables propias (clave → valor) en JSON, para contactos y destinos. */
internal fun datosAJson(m: Map<String, String>) = JSONObject().apply { m.forEach { (k, v) -> put(k, v) } }

internal fun datosDesdeJson(o: JSONObject?): Map<String, String> {
    if (o == null) return emptyMap()
    val m = LinkedHashMap<String, String>()
    o.keys().forEach { k -> m[k] = o.optString(k) }
    return m
}

/** Envíos guardados en el celular (preferencias "envios"). */
object Envios {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("envios", Context.MODE_PRIVATE)

    fun todos(ctx: Context): List<Envio> {
        val arr = JSONArray(prefs(ctx).getString("l", "[]") ?: "[]")
        return List(arr.length()) { desdeJson(arr.getJSONObject(it)) }
    }

    fun obtener(ctx: Context, id: Int) = todos(ctx).firstOrNull { it.id == id }

    fun guardar(ctx: Context, e: Envio) = guardarTodos(ctx, todos(ctx).filter { it.id != e.id } + e)

    fun borrar(ctx: Context, id: Int) = guardarTodos(ctx, todos(ctx).filter { it.id != id })

    /** Ids siempre nuevos (nunca se reutiliza el de un envío borrado, para no cruzar alarmas viejas). */
    fun nuevoId(ctx: Context): Int {
        val p = prefs(ctx)
        val id = maxOf(p.getInt("ultimo_id", 0), todos(ctx).maxOfOrNull { it.id } ?: 0) + 1
        p.edit().putInt("ultimo_id", id).commit()
        return id
    }

    /** Programados (por próxima fecha) y vencidos (el más reciente primero). */
    fun ordenados(ctx: Context): Pair<List<Envio>, List<Envio>> {
        val (prog, venc) = todos(ctx).partition { it.proxima > 0 }
        return prog.sortedBy { it.proxima } to venc.sortedByDescending { it.momento }
    }

    /** Al borrar un contacto: se lo quita de todos los envíos. Devuelve cuántos envíos cambiaron. */
    fun quitarContacto(ctx: Context, contactoId: Int): Int {
        var cambiados = 0
        val nueva = todos(ctx).map { e ->
            if (e.destinos.none { it.contactoId == contactoId }) e
            else { cambiados++; e.copy(destinos = e.destinos.filter { it.contactoId != contactoId }) }
        }
        if (cambiados > 0) guardarTodos(ctx, nueva)
        return cambiados
    }

    fun usosDe(ctx: Context, contactoId: Int) = todos(ctx).count { e -> e.destinos.any { it.contactoId == contactoId } }

    /** "Ana, Juan y 2 más". */
    fun nombres(ctx: Context, e: Envio, max: Int = 3): String {
        val mapa = Contactos.todos(ctx).associateBy { it.id }
        val n = e.destinos.map { mapa[it.contactoId]?.etiqueta ?: "(contacto borrado)" }
        if (n.isEmpty()) return "(sin contactos)"
        return if (n.size <= max) n.joinToString(", ") else n.take(max).joinToString(", ") + " y ${n.size - max} más"
    }

    fun titulo(ctx: Context, e: Envio) = e.titulo.ifBlank { "Mensaje para " + nombres(ctx, e) }

    /** Marca (o desmarca) como enviado el destino de ese contacto. Devuelve el envío actualizado. */
    fun marcarEnviado(ctx: Context, id: Int, contactoId: Int, enviado: Boolean = true): Envio? {
        val e = obtener(ctx, id) ?: return null
        val nuevo = e.copy(destinos = e.destinos.map { if (it.contactoId == contactoId) it.copy(enviado = enviado) else it })
        guardar(ctx, nuevo)
        return nuevo
    }

    /** Marca el SMS de ese contacto como enviado (o no). Devuelve el envío actualizado. */
    fun marcarSms(ctx: Context, id: Int, contactoId: Int, enviado: Boolean = true): Envio? {
        val e = obtener(ctx, id) ?: return null
        val nuevo = e.copy(destinos = e.destinos.map {
            if (it.contactoId == contactoId) it.copy(smsEnviado = enviado, smsFalla = if (enviado) "" else it.smsFalla) else it
        })
        guardar(ctx, nuevo)
        return nuevo
    }

    /** Grupo de WhatsApp: cambia cómo se le manda solo en este envío ([FormaGrupo.codigo]). */
    fun cambiarForma(ctx: Context, id: Int, contactoId: Int, forma: FormaGrupo): Envio? {
        val e = obtener(ctx, id) ?: return null
        val nuevo = e.copy(destinos = e.destinos.map { if (it.contactoId == contactoId) it.copy(forma = forma.codigo) else it })
        guardar(ctx, nuevo)
        return nuevo
    }

    /** Anota (o borra, con "") el motivo de la falla del SMS de ese contacto. */
    fun fallaSms(ctx: Context, id: Int, contactoId: Int, motivo: String): Envio? {
        val e = obtener(ctx, id) ?: return null
        val nuevo = e.copy(destinos = e.destinos.map { if (it.contactoId == contactoId) it.copy(smsFalla = motivo) else it })
        guardar(ctx, nuevo)
        return nuevo
    }

    /**
     * "Enviado a 1 de 3" ("" si todavía no se envió a nadie). Con SMS cuenta a los que ya no les falta nada.
     * Los programados en WhatsApp van aparte: "Programado en WhatsApp: 2 de 3".
     */
    fun progreso(e: Envio): String {
        val n = if (e.usaSms) e.destinos.count { it.listo && !(it.programado && !it.enviado) } else e.destinos.count { it.enviado }
        val sms = e.destinos.count { it.canal.sms }
        val detalle = if (sms > 0) " · SMS ${e.destinos.count { it.canal.sms && it.smsEnviado }} de $sms" else ""
        val prog = e.destinos.count { it.programado && !it.enviado }
        val partes = mutableListOf<String>()
        if (n > 0 || detalle.isNotEmpty()) partes += "Enviado a $n de ${e.destinos.size}$detalle"
        if (prog > 0) partes += "Programado en WhatsApp: $prog de ${e.destinos.count { it.canal.whatsapp }}"
        return partes.joinToString(" · ")
    }

    /** Marca (o desmarca) ese destino como programado en WhatsApp. Devuelve el envío actualizado. */
    fun marcarProgramado(ctx: Context, id: Int, contactoId: Int, programado: Boolean = true): Envio? {
        val e = obtener(ctx, id) ?: return null
        val nuevo = e.copy(destinos = e.destinos.map { if (it.contactoId == contactoId) it.copy(programado = programado) else it })
        guardar(ctx, nuevo)
        return nuevo
    }

    fun resumenTexto(e: Envio) =
        if (e.modo == ModoTexto.MISMO) e.texto else "Un texto por contacto (${e.destinos.size})"

    private fun guardarTodos(ctx: Context, lista: List<Envio>) {
        val arr = JSONArray()
        lista.sortedBy { it.id }.forEach { arr.put(aJson(it)) }
        prefs(ctx).edit().putString("l", arr.toString()).commit()   // commit: también se usa desde receivers
    }

    private fun aJson(e: Envio): JSONObject {
        val d = JSONArray()
        e.destinos.forEach {
            d.put(JSONObject().put("c", it.contactoId).put("t", it.texto).put("e", it.enviado)
                .put("k", it.canal.codigo).put("s", it.smsEnviado))
            if (it.smsOk) d.getJSONObject(d.length() - 1).put("so", true)
            if (it.smsTexto.isNotEmpty()) d.getJSONObject(d.length() - 1).put("st", it.smsTexto)
            if (it.smsFalla.isNotEmpty()) d.getJSONObject(d.length() - 1).put("sf", it.smsFalla)
            if (it.datos.isNotEmpty()) d.getJSONObject(d.length() - 1).put("dv", datosAJson(it.datos))
            if (it.forma.isNotEmpty()) d.getJSONObject(d.length() - 1).put("fg", it.forma)
            if (it.programado) d.getJSONObject(d.length() - 1).put("pw", true)
        }
        return JSONObject().put("id", e.id).put("titulo", e.titulo).put("modo", e.modo.codigo).put("texto", e.texto)
            .put("dest", d).put("momento", e.momento).put("alarma", e.alarma).put("activo", e.activo)
            .put("cerrado", e.cerrado).put("posp", e.pospuestoHasta).put("wa", e.whatsapp)
            .put("ocurr", e.ocurrencias).put("origen", e.origen).put("smsAuto", e.smsAuto)
            .apply { e.autoAbrir?.let { put("auto", it) }; if (e.programarWa) put("pwa", true) }
            .let { e.regla.ponerEn(it) }
    }

    private fun desdeJson(o: JSONObject): Envio {
        val d = o.optJSONArray("dest") ?: JSONArray()
        return Envio(
            id = o.getInt("id"), titulo = o.optString("titulo"), modo = ModoTexto.de(o.optString("modo", "M")),
            texto = o.optString("texto"),
            destinos = List(d.length()) {
                val x = d.getJSONObject(it)
                Destino(x.getInt("c"), x.optString("t"), x.optBoolean("e", false),
                    ModoEnvio.de(x.optString("k", "W")), x.optBoolean("s", false),
                    x.optBoolean("so", false), x.optString("st"), x.optString("sf"), datosDesdeJson(x.optJSONObject("dv")),
                    x.optString("fg"), x.optBoolean("pw", false))
            },
            momento = o.getLong("momento"), alarma = o.optBoolean("alarma", false),
            activo = o.optBoolean("activo", true), cerrado = o.optBoolean("cerrado", false),
            pospuestoHasta = o.optLong("posp", 0), whatsapp = o.optString("wa"),
            regla = Regla.desde(o), ocurrencias = o.optInt("ocurr", 0), origen = o.optInt("origen", 0),
            autoAbrir = if (o.has("auto")) o.optBoolean("auto") else null,
            smsAuto = o.optBoolean("smsAuto", false),
            programarWa = o.optBoolean("pwa", false)
        )
    }
}

/**
 * Contacto de la lista propia de la app (se carga a mano, como en Recordatorios).
 * [porDefecto]: forma parte del grupo Default (se elige solo en cada envío nuevo; clave "def", como Recordatorios).
 * [datos]: valores de las variables propias (columnas extra del CSV de contactos o cargados en su ficha;
 * clave normalizada → valor, ej. "empresa" → "Acme"). Se usan en cualquier envío como {empresa}.
 * [grupo]: es un grupo de WhatsApp (sin número; solo WhatsApp): [link] de invitación (opcional) y [forma] de envío.
 */
data class Contacto(val id: Int, val nombre: String, val numero: String, val porDefecto: Boolean = false,
                    val modo: ModoEnvio = ModoEnvio.WHATSAPP, val datos: Map<String, String> = emptyMap(),
                    val grupo: Boolean = false, val link: String = "", val forma: FormaGrupo? = null) {
    val etiqueta get() = nombre.ifBlank { numero }

    /** Grupo: la forma elegida; por link solo si tiene link. Sin elegir: por link si tiene link, si no Compartir. */
    val formaGrupo: FormaGrupo get() = formaEn(null)

    /** Forma para un envío: [codigo] del destino ("" = la del grupo); por link solo si tiene link. */
    fun formaEn(codigo: String?): FormaGrupo {
        val f = FormaGrupo.de(codigo) ?: forma ?: if (link.isNotBlank()) FormaGrupo.LINK else FormaGrupo.COMPARTIR
        return if (f == FormaGrupo.LINK && link.isBlank()) FormaGrupo.COMPARTIR else f
    }

    /** Segundo renglón en las listas: el número, o "Grupo de WhatsApp · Por link". */
    fun descripcion(codigoForma: String? = null) =
        if (grupo) "Grupo de WhatsApp · ${formaEn(codigoForma).corto}" else numero

    /**
     * WhatsApp pide formato internacional solo con dígitos (sin "+", espacios ni guiones).
     * Celulares de Argentina escritos como 54 + 10 dígitos (sin el 9): se agrega el 9 que pide WhatsApp.
     */
    fun numeroWhatsapp(): String {
        if (grupo) return ""
        val d = numero.filter { it.isDigit() }
        return if (d.length == 12 && d.startsWith("54") && !d.startsWith("549")) "549" + d.drop(2) else d
    }
}

/** Contactos guardados (preferencias "contactos", mismas claves que Recordatorios). */
object Contactos {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("contactos", Context.MODE_PRIVATE)

    fun todos(ctx: Context): List<Contacto> {
        val arr = JSONArray(prefs(ctx).getString("l", "[]") ?: "[]")
        return List(arr.length()) {
            val o = arr.getJSONObject(it)
            Contacto(o.optInt("id", 0), o.optString("nombre"), o.optString("numero"), o.optBoolean("def", false),
                ModoEnvio.de(o.optString("modo", "W")), datosDesdeJson(o.optJSONObject("datos")),
                o.optBoolean("g", false), o.optString("link"), FormaGrupo.de(o.optString("fg")))
        }
    }

    fun ordenados(ctx: Context) = todos(ctx).sortedBy { it.etiqueta.lowercase() }

    /** Grupo Default: se eligen solos al crear un envío nuevo. */
    fun defaults(ctx: Context) = ordenados(ctx).filter { it.porDefecto }

    fun marcarDefault(ctx: Context, id: Int, valor: Boolean) {
        obtener(ctx, id)?.let { guardar(ctx, it.copy(porDefecto = valor)) }
    }

    fun obtener(ctx: Context, id: Int) = todos(ctx).firstOrNull { it.id == id }

    fun guardar(ctx: Context, c: Contacto) {
        val lista = todos(ctx).toMutableList()
        val i = lista.indexOfFirst { it.id == c.id }
        if (i >= 0) lista[i] = c else lista.add(c)
        guardarTodos(ctx, lista)
    }

    fun borrar(ctx: Context, id: Int) = guardarTodos(ctx, todos(ctx).filter { it.id != id })

    fun nuevoId(ctx: Context) = (todos(ctx).maxOfOrNull { it.id } ?: 0) + 1

    /** Otro contacto con el mismo número (comparando solo dígitos), o null. Los grupos no cuentan. */
    fun duplicado(ctx: Context, numero: String, excepto: Int): Contacto? {
        val d = Contacto(0, "", numero).numeroWhatsapp()
        return todos(ctx).firstOrNull { it.id != excepto && !it.grupo && it.numeroWhatsapp() == d }
    }

    /** Otro grupo con el mismo nombre (sin mayúsculas ni tildes), o null. */
    fun grupoDuplicado(ctx: Context, nombre: String, excepto: Int): Contacto? {
        val k = Csv.normalizar(nombre)
        return todos(ctx).firstOrNull { it.id != excepto && it.grupo && Csv.normalizar(it.nombre) == k }
    }

    /** Guarda la lista completa (también lo usa la importación CSV, de una sola vez). */
    fun guardarTodos(ctx: Context, lista: List<Contacto>) {
        val arr = JSONArray()
        lista.forEach {
            arr.put(JSONObject().put("id", it.id).put("nombre", it.nombre).put("numero", it.numero).put("def", it.porDefecto)
                .put("modo", it.modo.codigo).apply {
                    if (it.datos.isNotEmpty()) put("datos", datosAJson(it.datos))
                    if (it.grupo) { put("g", true); put("link", it.link); it.forma?.let { f -> put("fg", f.codigo) } }
                })
        }
        prefs(ctx).edit().putString("l", arr.toString()).commit()
    }
}

/**
 * Validación de un número escrito a mano (igual que Recordatorios): lo busca en la agenda del celular
 * (solo ese número, no se lista la agenda) y se fija si WhatsApp lo marca con su cuenta ("com.whatsapp").
 * Necesita READ_CONTACTS.
 */
object Agenda {
    data class Resultado(val nombre: String, val tieneWhatsapp: Boolean)

    fun buscar(ctx: Context, numero: String): Resultado? {
        val digitos = numero.filter { it.isDigit() }
        if (digitos.length < 6) return null
        // Variantes del número: como se escribió, con "+", solo dígitos y los últimos 10 dígitos.
        val variantes = listOf(numero.trim(), "+$digitos", digitos, digitos.takeLast(10)).distinct()
        for (v in variantes) {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(v))
            val encontrado = runCatching {
                ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup._ID,
                    ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getLong(0) to (c.getString(1) ?: "") else null
                }
            }.getOrNull() ?: continue
            val (idContacto, nombre) = encontrado
            Registro.anotar(ctx, "Validación WA: «$nombre» encontrado en la agenda")
            return Resultado(nombre, tieneWhatsapp(ctx, idContacto))
        }
        return null
    }

    private fun tieneWhatsapp(ctx: Context, idContacto: Long): Boolean = runCatching {
        ctx.contentResolver.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts._ID),
            "${ContactsContract.RawContacts.CONTACT_ID} = ? AND " +
                "${ContactsContract.RawContacts.ACCOUNT_TYPE} IN ('com.whatsapp', 'com.whatsapp.w4b')",
            arrayOf(idContacto.toString()), null)?.use { it.count > 0 } ?: false
    }.getOrDefault(false)
}
