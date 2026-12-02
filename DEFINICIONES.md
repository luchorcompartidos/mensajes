# DEFINICIONES — Programador de Mensajes

> Definiciones de funciones grandes antes de programarlas. Las decisiones resumidas están en
> `DESARROLLO.md` (sección 4); acá queda el detalle para implementar.
> Estado: **confirmadas** (24-11-2026); sección D (grupos de WhatsApp) definida e implementada el 30-11-2026 (v0.0.19).

---

## 0. Apertura automática de WhatsApp (etapa 0.12 → Release Patch v0.0.12; núcleo 0.7.0) — **implementada**

### 0.1 Qué hace
A la hora del envío, si el celular está **desbloqueado**, se abre WhatsApp solo con el chat y el texto ya escritos (falta solo tocar "Enviar"). Con varios contactos, un chat por vez; al volver, "¿Se envió?" y sigue el próximo (como hoy).

### 0.2 Opción
- Ajustes: **"Abrir WhatsApp automáticamente" — ENCENDIDA por defecto**, se puede apagar. También cambiable en cada envío.
- Celular bloqueado, sin permiso u opción apagada → como hoy (alarma / notificación).
- La notificación sale **siempre** igual, como respaldo (si Android bloquea la apertura, la app no se entera).

### 0.3 Permiso "Mostrar sobre otras apps" (`SYSTEM_ALERT_WINDOW`)
- Se declara en el manifiesto (núcleo). **No se puede otorgar al instalar**: es acceso especial que da el usuario en Ajustes del sistema.
- La app: detecta si falta (`Settings.canDrawOverlays`); como la opción viene encendida, **avisa con un cartel en la pantalla principal** y lleva directo a la pantalla del permiso (`ACTION_MANAGE_OVERLAY_PERMISSION` con el paquete); vuelve a revisarlo al regresar. En Ajustes: "✓ concedido / ✗ falta [Conceder]". Si Android lo bloquea por app instalada a mano: *Info de la app > ⋮ > Permitir ajustes restringidos*.

### 0.4 Técnica
- Núcleo genérico: `Permisos` (consultar/pedir overlay) + al disparar el aviso pregunta a la app por `Manejador` qué abrir; si hay permiso, opción activa y no está bloqueado (`KeyguardManager`), lo abre.
- Apertura desde el receiver con `startActivity` (excepción por permiso overlay); en `PendingIntent`, opt-in `MODE_BACKGROUND_ACTIVITY_START_ALLOWED` (al enviar y al crear: target 35).

### 0.5 Validación
- Verificar el permiso en el APK compilado.
- Botón **"Probar apertura automática"** (envío de prueba en 1 minuto) y Registro de cada intento: abierto / no abierto y motivo.
- Casos en el celular de prueba (**Motorola Moto g84 5G, Android 15**): desbloqueado en inicio; usando otra app; bloqueado; sin permiso; opción apagada; varios contactos; WhatsApp Business.

---

## A. Importar / exportar con Google Sheets (CSV)

### A.1 Fuente: solo archivo CSV (por privacidad)
- En Sheets: *Archivo > Descargar > CSV*. En la app: "Importar…" → selector de archivos de Android.
- **No** se usa link publicado (los números quedarían públicos). Sin internet, sin login. Sirve también con Excel.
- Futuro posible (no ahora): Apps Script para sincronizar. Descartado: API de Google con login.

### A.2 Contactos (etapa 0.13 → Release Patch v0.0.13) — pantalla Contactos, menú "Importar…" / "Exportar…" — **implementada**
| Columna | Obligatoria | Uso |
|---|---|---|
| `numero` | sí | Se normaliza como hoy (`numeroWhatsapp`, 549…). |
| `nombre` | no | Si falta, se muestra el número. |
| `lista` | no | Una o varias separadas por `,`; se crean las que no existan y se agrega el contacto. |
| `default` | no | "sí" = grupo Default. |
| `modo` | no | Se suma en la etapa SMS: WhatsApp / SMS / Ambos. |
- **Duplicados** (mismo número normalizado): se **actualiza el nombre** sin preguntar. Solo cambia la lista de contactos **de la app** (no la agenda de Android ni WhatsApp). Efecto: los envíos no enviados muestran y usan en `{nombre}` el nombre nuevo (los envíos guardan el contacto, no el nombre).
- **Exportar contactos a CSV**: mismas columnas; el archivo se comparte o se guarda con el selector de Android (respaldo o para armar la planilla).
- Implementado (`Csv.kt`): el número se guarda normalizado (solo dígitos, 549…); `default` solo **marca** ("sí", "x", "1", TRUE de casilla de Sheets), no desmarca; nombre vacío no borra el nombre existente; encabezados alternativos `telefono`/`celular`/`whatsapp` y `listas`. Número repetido en el archivo = error de esa fila; número en formato científico (`5,49E+12`, típico de Excel) = error con ayuda; 10 dígitos o menos = aviso "¿sin código de país?" (se importa igual). Archivo UTF-8 o Windows-1252 (Excel).
- Exportar: se guarda con el selector de Android (ahí aparece también Google Drive); UTF-8 con BOM, separador `,`, `default` = sí/no. No hay botón "Compartir" aparte (necesitaría un proveedor de archivos; a sumar si hace falta).

### A.3 Envíos (etapa 0.14 → Release Patch v0.0.14) — pantalla principal, botón "Importar" — **implementada**
| titulo | fecha | hora | numero | texto | alarma | repeticion | veces |
|---|---|---|---|---|---|---|---|
| Recordatorio turno | 02/12/2026 | 18:30 | 3514445566 | Hola {nombre}, te recuerdo el turno | sí | semanal | 4 |
- Una fila por destinatario. Filas con mismo `titulo` + `fecha` + `hora` = un envío. Textos iguales → "mismo texto"; distintos → "un texto por contacto".
- `numero` o `nombre` de un contacto existente (si hay dos con ese nombre: error, poner el número); los números nuevos se crean como contactos con el `nombre` de la fila. Los contactos que ya existen **conservan su nombre**.
- Variables iguales que en la app. Obligatorias: `fecha`, `hora`, `texto` y `numero` o `nombre`; `titulo` opcional.
- **Opcionales** (decisión 24-11): `alarma` sí/no (vacía = la de Ajustes); `repeticion` diaria / semanal / mensual / anual / no (semanal, mensual y anual toman el día de la `fecha`); `veces` = terminar después de X veces (solo si se repite). Se toman de la primera fila del envío que las tenga (aviso si otra fila dice otra cosa).
- **Ya existe** (mismo título, fecha y hora, sin cerrar): se **actualiza** (decisión 24-11): se suman los destinatarios nuevos y los pendientes toman el texto del archivo; los ya enviados no cambian. `alarma`/`repeticion` solo se cambian si vienen en el archivo y el envío sigue programado. Nunca se borra nada.
- Errores: fecha/hora inválidas, sin texto, número inválido o en formato científico, contacto inexistente, destinatario repetido en el mismo envío, fecha ya pasada (sin repetición), repetición o veces no reconocidas. Con repetición y fecha pasada: empieza en la próxima vez (aviso).
- Formatos aceptados: fecha `dd/mm/aaaa` (también `d/m/aa`, `-` o `.`, y `aaaa-mm-dd`); hora `hh:mm` (también `hh:mm:ss`, `18.30` o `6:30 p. m.`).
- Implementado en `CsvEnvios.kt` (usa `Csv` y el diálogo común `dialogoImportacion` de `Csv.kt`).

### A.4 Reglas del lector
- Primera fila = encabezados, sin importar mayúsculas, tildes ni orden; columnas desconocidas se ignoran.
- Separador `,` o `;` detectado solo; comillas con comas y saltos de línea respetadas.
- Fecha `dd/mm/aaaa`, hora `hh:mm` (24 h).
- **Vista previa antes de importar**: "N nuevos · M ya existen (se actualiza el nombre) · K con error" + lista de errores por fila → Importar / Cancelar.
- Lo importado se **copia** (no queda enlazado). Reimportar suma y actualiza, **nunca borra**.
- Columnas extra = variables propias (ver A.5).

### A.5 Variables desde la planilla (etapa 0.16 → Release Patch v0.0.17) — **implementada**
- **Origen: los dos CSV** (decisión 24-11). Cada columna que el lector no conoce es una variable propia: el encabezado se normaliza ("Monto a pagar" → `{monto_a_pagar}`; sin mayúsculas ni tildes; espacios y signos → `_`).
  - **CSV de contactos**: el valor queda **en el contacto** (`Contacto.datos`) y sirve en cualquier envío (ej. `{empresa}`). Reimportar: una celda vacía **no borra** el valor que tenía. Exportar suma una columna por variable.
  - **CSV de envíos**: el valor queda **en ese destinatario de ese envío** (`Destino.datos`, ej. `{turno}`) y **pisa** al del contacto. Al actualizar un envío existente, solo los pendientes toman los valores nuevos (celda vacía no borra).
- No pueden ser variables: encabezados vacíos, columnas que el lector ya usa (`Variables.RESERVADAS`) ni nombres de variables de la app (`nombre`, `fecha`…): aviso en la vista previa. Dos columnas con la misma variable: vale la primera.
- **Sin valor** (decisión 24-11): la variable se reemplaza por nada (se acomodan los espacios, como `{nombre}` vacío) y se **avisa** en la vista previa de la importación ("Fila N: sin valor para {monto}"), en la edición del envío y en la pantalla de envío. Una llave que no es ninguna variable conocida sigue quedando tal cual.
- En la app: "Insertar variable" lista también las propias; la vista previa de plantillas las muestra como «monto»; la **ficha del contacto** muestra y edita sus datos ("Agregar dato…"; vacío = sin valor). Los valores del envío no se editan en la app (se cambian reimportando).
- Copias: plantillas, listas y repetición se comportan como siempre (cada vez de un envío que se repite conserva los valores del envío).

---

## B. SMS (etapa 0.15) — **implementada** (parte A v0.0.15, núcleo 0.8.0; parte B v0.0.16)
Parte A: B.1, B.2 "Preguntar antes" con marca automática, B.3 en el editor (contador + detalle), B.4 permiso y datos, columna `modo` del CSV de contactos.
Parte B: B.2 "Automático" y "Reintentar" / "Abrir app de SMS"; B.3 control "se dividiría en N partes" al enviar y al guardar (automático), "Convertir caracteres", Ajustes (interruptor general + SMS de prueba).

### B.1 Canal: por contacto, como Recordatorios
- Cada contacto tiene modo: **WhatsApp / SMS / Ambos** (los existentes quedan en WhatsApp).
- **En cada envío**, cada destinatario arranca con el modo de su contacto y se puede cambiar **solo para ese envío** (solo WhatsApp / solo SMS / ambos) o quitarlo. No cambia el contacto ni otros envíos. (Recordatorios no tiene este ajuste por destinatario; alinear si se migra.)

### B.2 Modo de envío del SMS
- Por defecto **"Preguntar antes"**: notificación/alarma con botón "Enviar SMS"; al tocarlo se mandan todos los SMS del envío.
- Opcional **"Automático"** (se elige en cada envío): al llegar la hora se mandan solos, sin alarma; notificación "SMS enviado a N de M". Con WhatsApp pendiente, el aviso de WhatsApp sale igual. No con lo perdido con el celular apagado (avisa con "Enviar SMS").
- Android confirma si cada SMS salió → la app **marca enviado sola**. Si falla: aviso con "Reintentar" y "Abrir app de SMS".
- Variables, plantillas, listas, Default, repetición, posponer y "Enviar ahora": igual que WhatsApp.

### B.3 Largo y costo: igual que Recordatorios
Se llevan al núcleo (`Sms.kt`) las funciones de Recordatorios (`Envios.medir`, `descripcionTamanio`, `convertirGsm`, `caracteresUnicode`, `convertible`, `paraSms`, `controlarTamanioSms`, `editarSms`, `enviarSmsPrueba`), con el mismo comportamiento:
- Cálculo oficial de Android (`SmsMessage.calculateLength`).
- **En el editor**: línea corta siempre visible debajo del texto ("142 caracteres · 1 SMS"); al tocarla, o si se divide, el detalle de Recordatorios: "2 SMS · 95 caracteres · codificación Unicode (70 por SMS; 67 si se divide)" + "Fuerzan Unicode: á ó".
- **"Convertir caracteres"** (solo los que fuerzan Unicode: tildes, comillas, guiones, "…", "→"…), visible solo si se divide y la conversión cambia algo; se aplica a ese envío.
- Si se divide: "El SMS se dividiría en N partes" + destinatarios y SMS por cada uno → **Enviar igual / Editar SMS / No enviar SMS / Convertir caracteres**. Editar SMS: contador en vivo y "✓ entra en 1 SMS", solo para ese envío.
- **Modo automático**: ese control se hace **al guardar el envío** (no hay nadie para responder a la hora del envío).
- Ajustes: interruptor general de SMS y "Enviar SMS de prueba" (con confirmación de envío real y posible costo).
- Implementación (v0.0.16): "Convertir caracteres" está dentro del control (no en el editor, para no cambiar el texto de WhatsApp). Con variables, una pregunta por texto distinto. `enviarSmsPrueba` pasó al núcleo en la 0.9.0 (`Sms.enviarPrueba`, junto con `Sms.enCamino`/`olvidar`); el aviso del resultado sigue en la app.

### B.4 Datos técnicos
- `SEND_SMS` se pide la primera vez que se usa SMS. Si Android lo bloquea (app instalada a mano): *Info de la app > Permitir ajustes restringidos*.
- `SmsManager.sendMultipartTextMessage` con `PendingIntent` de resultado (Recordatorios hoy no usa resultado: en Mensajes sí, para la marca automática).
- Datos: `Contacto` suma `modo`; `Destino` suma `canal` del envío; `Envio` suma `smsAuto`. Datos viejos = WhatsApp.
- Primera versión con la SIM predeterminada; elegir SIM, después.
- A probar: envío automático con pantalla apagada y ahorro de batería.

---

## D. Grupos de WhatsApp (etapa 0.18 → Release Patch v0.0.19) — **implementada**

### D.1 Límite de WhatsApp
- WhatsApp no deja a otras apps leer los grupos de la cuenta ni mandar mensajes a un grupo (sin accesibilidad, descartada). La Groups API de Meta es solo para números de empresa, con grupos creados por la empresa y paga por mensaje: no sirve. Bibliotecas no oficiales: no (riesgo de bloqueo del número).
- Por eso, como con los contactos, **la app abre WhatsApp y el usuario toca "Enviar"**; se usan las **dos alternativas** siguientes.

### D.2 Grupo como destinatario
- Elemento nuevo **"Grupo de WhatsApp"** en la lista propia de Contactos: nombre (obligatorio) + link de invitación (`https://chat.whatsapp.com/…`, opcional) + forma de envío. Se puede usar en envíos, listas y grupo Default como un contacto más.
- Solo WhatsApp (no SMS). Variables: `{nombre}` = nombre del grupo; `{primer_nombre}` = primera palabra; `{saludo}`, `{dia}`, `{fecha}`, `{hora}` y las propias ("Datos para variables") igual que un contacto.
- Mismo flujo de envío: notificación / alarma / apertura automática → pantalla de envío → abre WhatsApp → al volver, **"¿Se envió?"**. WhatsApp común o Business según Ajustes (o el envío).

### D.3 Forma de envío (por grupo; se puede cambiar en cada envío)
1. **Por link** (necesita el link): la app **copia el texto al portapapeles** (con las variables ya reemplazadas), avisa "Texto copiado: pegalo en el grupo" y abre el link con WhatsApp (`ACTION_VIEW` con el paquete elegido). El usuario mantiene apretado → Pegar → Enviar.
2. **Compartir**: abre "Compartir" de WhatsApp (`ACTION_SEND`, `text/plain`, con el paquete elegido) con el **texto precargado**; el usuario elige el grupo en la lista de WhatsApp y toca Enviar. No necesita link.
- Por defecto: **Por link** si el grupo tiene link; si no, **Compartir**.

### D.4 Implementado (v0.0.19)
- Contactos: botón "Agregar grupo de WhatsApp" (`editarGrupo`); Guardar valida sin cerrar la ventana: nombre obligatorio y sin repetir, link `https://chat.whatsapp.com/…` (acepta sin `https://`), "Por link" necesita link. El grupo es un `Contacto` con `grupo = true` (sin número; modo WhatsApp).
- Al enviar: Por link → portapapeles + `ACTION_VIEW` del link (aviso "Texto copiado…"); Compartir → `ACTION_SEND` `text/plain` (sin WhatsApp instalado, selector de Android). "¿Se envió?" con el botón **"Probar con Compartir"** en los grupos por link, por si el link abre "Unirse" en vez del chat (queda en Compartir en ese envío).
- Edición del envío: tocando la lista, cada grupo ofrece Por link / Compartir / Quitar, solo para ese envío (`Destino.forma`).
- CSV de contactos: columnas `tipo` (contacto/grupo), `link` y `forma` (link/compartir), confirmadas al implementar. Grupo = por nombre; número ignorado (aviso); SMS no (aviso); celda vacía no borra link ni forma. Exportar suma esas tres columnas solo si hay grupos.
- **A probar en el celular:** si el link de un grupo del que ya se es miembro abre el chat o solo "Unirse". Si abre "Unirse", conviene Compartir por defecto.

---

## E. Programar en WhatsApp (etapa 0.19 → Release Patch v0.0.20) — **implementada**

### E.1 Límite de WhatsApp
- WhatsApp sumó **"Programa el mensaje"** (beta de Android, dic 2026): después de escribir, se mantiene apretado ➤ y se elige fecha y hora; **entre 10 minutos y 2 semanas antes**. Sale aunque el celular esté apagado o sin conexión.
- No hay API, intent ni parámetro de link (`wa.me`, `ACTION_SEND`) que la active: solo se usa a mano. Accesibilidad descartada (frágil, contra los términos y contra la decisión de la app). La Cloud API de Meta no sirve (números de empresa).
- Por eso es **semiautomático**: la app abre el chat con el texto y el usuario programa.

### E.2 Cómo funciona
- **Opción por envío** "Programar en WhatsApp" (No / Sí; en la edición, arriba de "Abrir WhatsApp automáticamente").
- Pantalla de envío: botón **"Programar en WhatsApp: X (n de m)"** → abre el chat (o el grupo, por link o Compartir) con el texto y muestra una **burbuja flotante** arriba: "mantené apretado ➤ → «Programa el mensaje» → elegí jue 3 dic, 17:00" (permiso "Mostrar sobre otras apps", el de la apertura automática; tocarla la cierra; se va sola a los 5 min o al volver). Sin el permiso: aviso con "Dar permiso" / "Abrir WhatsApp igual" y la indicación como mensaje.
- Al volver: **"¿Quedó programado?"** → *Sí, programado* (`Destino.programado`; ya no está pendiente por WhatsApp y encadena con el próximo) / *Se envió ya* (marca enviado; por si Compartir lo mandó directo) / *No*.
- Con todos programados (y sin SMS por mandar) el envío **se cierra** ("WhatsApp lo manda el …"); la app no avisa a la hora. Con SMS, el SMS sigue a la hora como siempre.
- Variables `{fecha}`, `{hora}`, `{dia}`, `{saludo}`: en este modo toman la **hora programada** (no la del momento en que se abre WhatsApp).

### E.3 Ventana de 2 semanas
- Constantes en `ProgramarWa`: mínimo 11 min (10 + 1 de margen), máximo 14 días − 1 hora (margen).
- **Más lejos**: el **aviso previo** del núcleo (`Aviso.previo`, ya existente) suena al abrirse la ventana y muestra la notificación **"Ya podés programarlo en WhatsApp"** (canal propio "Programar en WhatsApp"; tocarla abre la pantalla de envío y WhatsApp con el primero). La tarjeta de la principal dice "Programar en WhatsApp desde el …".
- **Dentro de la ventana** al guardar: pregunta "¿Lo hacés ahora?" (Programar ahora / Más tarde = queda la notificación). La tarjeta muestra el botón principal **"Programar en WhatsApp"**.
- **Menos de 10 minutos o vencido**: ya no se puede; se envía como siempre (notificación, alarma, apertura automática).
- Tocar un contacto: Programar en WhatsApp / Enviar ahora; si ya está programado: Quitar la marca (si se borró en WhatsApp) / Enviar ahora.

### E.4 Repetición, edición y borrado
- **Se repite**: cada vez se programa por separado. Lo programado se marca en el envío original; al llegar la hora, la vez separada **conserva** esas marcas (si no falta nadie se cierra sola, sin aviso) y el original sigue de cero. Si la próxima vez ya está dentro de la ventana (ej. diaria), avisa enseguida.
- **Editar** fecha, hora o texto de algo ya programado (o quitar a ese contacto): aviso "editalo o borralo en WhatsApp" y esos destinatarios vuelven a quedar para programar.
- **Borrar** un envío con algo programado: el aviso de borrado recuerda borrarlo en cada chat de WhatsApp.
- CSV de envíos: **sin columna** para este modo por ahora (se activa en la edición).

---

## C. Orden de etapas
1. Probar la v0.0.11 (pendiente).
2. **0.12** — Apertura automática de WhatsApp (sección 0) → Patch v0.0.12.
3. **0.13** — Importar y exportar contactos (CSV) → Patch v0.0.13 (**hecha**).
4. **0.14** — Importar envíos (CSV) (**hecha**).
5. **0.15** — SMS (núcleo `Sms.kt`, modo por contacto y por envío, largo y costo): **hecha** (parte A v0.0.15, parte B v0.0.16).
6. **0.16** — Variables desde la planilla (A.5) → Patch v0.0.17 (**hecha**).
7. **0.17** — Mínimo Android 10 → Patch v0.0.18 (**hecha**).
8. **0.18** — Grupos de WhatsApp (sección D): por link y por Compartir → Patch v0.0.19 (**hecha**).
9. **0.19** — Programar en WhatsApp (sección E) → Patch v0.0.20 (**hecha**).
10. Después: elegir SIM, Apps Script.
- Migración de Recordatorios al núcleo: **por ahora no**.
