package com.mismensajes.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.mis.nucleo.Notificador
import com.mis.nucleo.Programador
import com.mis.nucleo.Registro
import com.mis.nucleo.Tiempo

/**
 * Modo "Programar en WhatsApp" (etapa 0.19): usa la función de WhatsApp "Programa el mensaje"
 * (mantener apretado ➤ y elegir fecha y hora). WhatsApp no deja a otras apps activarla (no hay API,
 * intent ni parámetro de link), así que la app abre el chat con el texto cargado, muestra una burbuja
 * con la fecha y hora a elegir, y al volver pregunta "¿Quedó programado?". Desde ahí WhatsApp lo manda
 * solo, aunque el celular esté apagado.
 * WhatsApp deja programar entre 10 minutos y 2 semanas antes: más lejos, la app avisa cuando se abre la
 * ventana (aviso previo del núcleo); con menos de 10 minutos, se envía como siempre.
 */
object ProgramarWa {
    private const val MINUTO = 60_000L
    private const val HORA = 60 * MINUTO
    private const val DIA = 24 * HORA

    /** Mínimo de WhatsApp: 10 minutos (+1 de margen, por lo que se tarda en elegir la hora). */
    const val MINIMO = 11 * MINUTO
    /** Máximo de WhatsApp: 2 semanas (−1 hora de margen). */
    const val MAXIMO = 14 * DIA - HORA

    private const val CANAL = "programar_wa"
    private const val BASE_NOTIF = 3_000_000

    enum class Ventana { ANTES, ABIERTA, TARDE }

    /** ANTES = todavía falta más de 2 semanas; ABIERTA = se puede programar ya; TARDE = ya no (vencido o < 10 min). */
    fun ventana(e: Envio, ahora: Long = System.currentTimeMillis()): Ventana {
        val falta = e.momento - ahora
        return when {
            !e.activo || e.cerrado || falta < MINIMO -> Ventana.TARDE
            falta > MAXIMO -> Ventana.ANTES
            else -> Ventana.ABIERTA
        }
    }

    /** Desde cuándo se puede programar en WhatsApp. */
    fun desde(e: Envio) = e.momento - MAXIMO

    /** Queda alguien por programar en WhatsApp (modo activo, todavía programado y con pendientes). */
    fun corresponde(e: Envio) = e.programarWa && e.activo && !e.cerrado && e.pendientes.isNotEmpty()

    /** Aviso previo del núcleo: cuando se abre la ventana (0 = ninguno; el núcleo ignora los ya pasados). */
    fun previo(e: Envio): Long = if (corresponde(e)) desde(e) else 0L

    /** "jue 3 dic, 17:00". */
    fun cuando(e: Envio) = Tiempo.completo(e.momento)

    fun crearCanal(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CANAL) != null) return
        nm.createNotificationChannel(NotificationChannel(CANAL, "Programar en WhatsApp",
            NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Aviso de que ya se puede programar un envío en WhatsApp (hasta 2 semanas antes)"
        })
    }

    /** Pantalla de envío en modo programar (abre WhatsApp con el primer pendiente). */
    fun intent(ctx: Context, id: Int): Intent = Intent(ctx, EnviarActivity::class.java)
        .putExtra(Programador.EXTRA_ID, id)
        .putExtra(EnviarActivity.EXTRA_PROGRAMAR, true)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    /** Si ya se puede programar y queda alguien: avisa "Ya podés programarlo en WhatsApp". */
    fun revisarVentana(ctx: Context, e: Envio?) {
        if (e == null || !corresponde(e) || ventana(e) != Ventana.ABIERTA) return
        avisar(ctx, e)
    }

    /** Notificación "Ya podés programarlo en WhatsApp" (tocarla abre la pantalla de envío en modo programar). */
    fun avisar(ctx: Context, e: Envio) {
        crearCanal(ctx)
        val pi = PendingIntent.getActivity(ctx, BASE_NOTIF + e.id, intent(ctx, e.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = e.pendientes.size
        val texto = "Para el ${cuando(e)}" + (if (n > 1) " · $n destinatarios" else "") +
            ". Tocá para abrir WhatsApp y dejarlo programado: después sale solo, aunque el celular esté apagado."
        val notif = Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_notif_msg)
            .setContentTitle("Ya podés programarlo en WhatsApp: " + Envios.titulo(ctx, e))
            .setContentText(texto)
            .setStyle(Notification.BigTextStyle().bigText(texto))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(pi)
            .addAction(Notificador.boton(ctx, "Programar en WhatsApp", pi))
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(BASE_NOTIF + e.id, notif)
        Registro.anotar(ctx, "#${e.id} aviso: ya se puede programar en WhatsApp")
    }

    /** Al borrar: lo programado en WhatsApp sigue allá ("" si no hay nada programado). */
    fun avisoBorrar(ctx: Context, e: Envio): String {
        val n = e.destinos.filter { it.programado && !it.enviado }
        if (n.isEmpty() || e.cerrado && e.momento < System.currentTimeMillis()) return ""
        val nombres = n.joinToString(", ") { Contactos.obtener(ctx, it.contactoId)?.etiqueta ?: "(contacto borrado)" }
        return "\n\nOjo: en WhatsApp sigue programado para $nombres. Si no querés que salga, borralo en cada chat " +
            "(mantené apretado el mensaje programado)."
    }

    fun quitarAviso(ctx: Context, id: Int) =
        ctx.getSystemService(NotificationManager::class.java).cancel(BASE_NOTIF + id)

    /** Texto de la burbuja según a quién se le programa. */
    fun indicacion(c: Contacto, forma: FormaGrupo?, e: Envio): String {
        val pasos = "mantené apretado ➤ → «Programa el mensaje» → elegí ${cuando(e)}"
        return when {
            !c.grupo -> "En WhatsApp: $pasos"
            forma == FormaGrupo.LINK -> "En el grupo: pegá el texto y $pasos"
            else -> "Elegí el grupo «${c.etiqueta}»; en el chat, $pasos"
        }
    }
}

/**
 * Burbuja flotante sobre WhatsApp (permiso "Mostrar sobre otras apps", el mismo de la apertura automática)
 * con la fecha y hora a elegir. Va arriba (no tapa el teclado ni el botón ➤). Tocarla la cierra; también
 * se va sola a los 5 minutos y al volver a la app.
 */
object Burbuja {
    private var vista: View? = null
    private val manejador = Handler(Looper.getMainLooper())
    private const val DURACION = 5 * 60_000L

    fun permitida(ctx: Context) = Settings.canDrawOverlays(ctx)

    /** Devuelve false si no hay permiso o no se pudo mostrar. */
    fun mostrar(ctx: Context, texto: String): Boolean {
        quitar(ctx)
        if (!permitida(ctx)) return false
        val app = ctx.applicationContext
        val dp = app.resources.displayMetrics.density
        val caja = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * dp).toInt(), (10 * dp).toInt(), (16 * dp).toInt(), (10 * dp).toInt())
            background = GradientDrawable().apply { setColor(0xF01B5E20.toInt()); cornerRadius = 16 * dp }
            elevation = 8 * dp
            addView(TextView(app).apply {
                text = texto
                textSize = 15f
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
            })
            addView(TextView(app).apply {
                text = "Tocá esta burbuja para cerrarla"
                textSize = 12f
                setTextColor(0xCCFFFFFF.toInt())
            })
            setOnClickListener { quitar(app) }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP
            horizontalMargin = 0.03f
            y = (56 * dp).toInt()
        }
        return try {
            app.getSystemService(WindowManager::class.java).addView(caja, params)
            vista = caja
            manejador.postDelayed({ quitar(app) }, DURACION)
            true
        } catch (e: Exception) {
            Registro.anotar(app, "Burbuja de «Programar en WhatsApp» no se pudo mostrar: ${e.message}")
            false
        }
    }

    fun quitar(ctx: Context) {
        manejador.removeCallbacksAndMessages(null)
        val v = vista ?: return
        vista = null
        runCatching { ctx.applicationContext.getSystemService(WindowManager::class.java).removeView(v) }
    }
}
