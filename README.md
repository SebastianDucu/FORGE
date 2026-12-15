# FORGE

App de gimnasio y nutrición: rutinas periodizadas, plan de comidas, coach con IA, foto del plato, progreso y Health Connect.

## Descargar la APK
1. Ve a la pestaña **Actions** de este repositorio.
2. Abre la última ejecución de **Compilar APK y AAB** con el círculo verde.
3. En **Artifacts** descarga **FORGE-apk-debug** y descomprímelo.
4. Pasa `app-debug.apk` a tu celular, ábrelo y permite instalar desde orígenes desconocidos.

Cada cambio que se sube a `main` vuelve a compilar la APK automáticamente.

## Estructura
- Raíz: proyecto de Android Studio (`app/`, Gradle).
- `app/src/main/assets/www/index.html`: la app (HTML, CSS y JavaScript).
- `web/index.html`: la misma app para navegador.
- `google-play/`: ficha de la tienda, política de privacidad, ícono, gráfico y capturas.
- `docs/`: guías de nube (Firebase), publicación en Google Play y marca.

## Más detalles

- `web/index.html`: la app web completa en un solo archivo. Ábrelo en cualquier navegador.
- `android/`: proyecto de Android Studio que convierte la app web en una APK. Funciona sin internet y trae la fuente Poppins incluida.

## Opción 1: generar la APK con Android Studio (recomendado)

1. Instala Android Studio desde developer.android.com/studio.
2. Abre Android Studio, elige **Open** y selecciona la carpeta del repositorio.
3. Espera a que termine la sincronización de Gradle. La primera vez descarga el SDK y tarda unos minutos.
4. Ve a **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.
5. Cuando termine, pulsa **locate**. La APK queda en `app/build/outputs/apk/debug/app-debug.apk`.
6. Pasa ese archivo a tu celular e instálalo. Android te pedirá permitir la instalación de "orígenes desconocidos".

Para publicarla en Google Play usa **Build > Generate Signed App Bundle / APK** y crea tu propia llave de firma. Guárdala bien, porque sin ella no podrás actualizar la app.

## Opción 2: generar la APK en GitHub sin instalar nada

2. GitHub Actions compila la APK automáticamente con el archivo `.github/workflows/build-apk.yml`.
3. Entra a la pestaña **Actions**, abre la última ejecución y descarga `FORGE-apk`.

## Cómo actualizar la app

Si cambias `web/index.html`, copia los cambios en `android/app/src/main/assets/www/index.html`. En la versión Android, la fuente se carga desde la carpeta `fonts` en vez de Google Fonts. Después vuelve a compilar.

## Guías nuevas
- `CUENTA_EN_LA_NUBE.md`: cómo activar la cuenta y el ranking en la app Android con Firebase (gratis).
- `PUBLICAR_EN_GOOGLE_PLAY.md`: paso a paso para publicar, con llave de firma, AAB y formularios.
- `google-play/`: ficha de la tienda, política de privacidad, ícono, gráfico destacado y 6 capturas.

## Versión 3.3.1: revisión
- Segunda auditoría: recorrido automático de todos los botones a 360 y 414 px, revisión del código Android y corrección de 10 fallas (ver la conversación).

## Versión 3.3: foto del plato
- Toma una foto de tu comida: la IA identifica cada alimento y estima gramos, calorías, proteína, carbohidratos y grasa.
- Puedes corregir los gramos o quitar alimentos antes de guardar; todo se recalcula al instante.
- En la web publicada usa Claude con tu cuenta; en Android abre la cámara y usa tu clave de la API de Claude (Perfil > Coach con IA).
- Las fotos no se guardan en la app.

## Versión 3.2: entrenar mejor
- Chequeo diario antes de entrenar (sueño, energía, estrés y dolor): si llegas cansado, la app baja series e intensidad ese día.
- Pantalla de entrenamiento nueva: temporizador circular grande, vista del siguiente ejercicio, pantalla siempre encendida y botones más grandes.
- Calculadora de discos para cualquier peso y series de calentamiento con pesos calculados.
- Fuerza por ejercicio: gráfica del 1RM estimado, mejor serie y nivel (novato a élite) según tu peso.
- Porcentaje de grasa con el método de la Marina de EE. UU., masa grasa y masa magra, y opción de usarlo en tu plan.
- Prueba de pasos en vivo que muestra si el podómetro, el permiso y Health Connect funcionan.

## Versión 3.1: precisión
- Gasto diario real: con tu peso y tus comidas de 2 a 4 semanas calcula cuánto gastas de verdad y, si quieres, ajusta tu plan con eso.
- Datos del reloj en Inicio: calorías activas, sueño y pulso (como referencia).
- Calorías de cada entreno calculadas con tu pulso si tienes reloj; sin reloj, con la intensidad del entreno.
- Health Connect actualizado a la versión estable 1.1.0, con sueño, historial de pasos de 30 días y lectura en segundo plano.
- Podómetro: el conteo sobrevive a los reinicios del teléfono. Android no deja leer el sensor con la app cerrada, así que sin Health Connect cada día cuenta desde que abres FORGE; con Health Connect (Google Fit o Samsung Health, aunque no tengas reloj) se cuenta el día completo.
- Aviso de pasos a las 19:30 y aviso de días con comida incompleta.

## Versión 3
- Auditoría completa: 14 fallas corregidas, probada con 1.296 rutinas y 336 días de comidas.
- Coach con IA entrenado solo para entrenamiento, nutrición y recuperación, con base de conocimiento sin conexión.
- Presentación completa antes del registro: para qué sirve, para quién es, entrenamiento pesado, demostraciones, miniaturas de uso, ficha de descarga y preguntas frecuentes.
- Logo y paleta definitivos (ver MARCA.md) y rediseño de toda la interfaz.

## Versión 2
- Cuenta en la nube: en la web publicada se guarda en tu cuenta de Claude; en Android, con Firebase.
- Health Connect (Google Fit, Samsung Health, relojes y básculas) y podómetro del teléfono.
- Recordatorios nativos de entreno, comidas, agua y pesaje, y aviso de fin de descanso con la pantalla bloqueada.
- Escáner de código de barras con Open Food Facts, más de 120 alimentos y alimentos personalizados.
- Coach con IA: Claude en la web publicada, o con tu clave de API en Android; coach básico sin conexión.
- Retos de 14 a 30 días, ranking semanal con amigos por código y tarjeta para compartir el progreso.
- Interfaz nueva: botón central de entrenar, anillos del día, accesos rápidos y transiciones.

## Qué incluye

- Registro paso a paso: nombre, sexo, edad, estatura, peso, meta, experiencia, equipo, lesiones, dieta y chequeo de salud.
- Análisis: IMC, metabolismo basal (Mifflin-St Jeor o Katch-McArdle), gasto diario, calorías, macros, agua y semanas a la meta.
- Rutinas de 3 a 6 días con 70 ejercicios ilustrados, mesociclos de 6 semanas con descarga, RIR por semana, tempo, drop sets, superseries, rest-pause y finalizadores HIIT.
- Programa para mujer: enfoque en glúteo, femoral, pierna y postura, con ejercicios marcados como recomendados, bombeos finales y circuitos de glúteo.
- Programa para hombre: fuerza pesada con básicos de barra (4 a 10 repeticiones), pirámides, rest-pause, clusters y un finalizador metabólico duro en cada sesión.
- Ejercicios de campeones del culturismo (press Arnold, remo Kroc, remo Meadows, remo Yates, curl Scott, sentadilla péndulo, sissy, pec deck y más), cada uno con su origen.
- Demostración animada de cada ejercicio, con pausa y enlace a videos cortos en YouTube.
- Programación por objetivo: superseries quemagrasa y descansos cortos, día metabólico opcional, myo-reps y progresión lineal para ganar músculo, y volumen semanal por músculo.
- Más de 115 ejercicios, incluidos 12 de acondicionamiento metabólico.
- Guía paso a paso de cada ejercicio para principiantes: posición, respiración, errores comunes y una versión más fácil.
- Exclusión automática de ejercicios según lesiones de hombro, rodilla o espalda baja.
- Sesión en vivo con registro de kilos y repeticiones, temporizador de descanso con vibración y sonido, sugerencia de sobrecarga progresiva y récords con 1RM estimado.
- Plan de comidas con gramos exactos, ciclado de carbohidratos, opción vegetariana y sin lactosa, cambio de opciones y lista de compras semanal.
- Progreso con gráfica de peso y promedio de 7 días, medidas, calendario, fotos antes y después, historial, logros y ajuste automático de calorías si te estancas.
- Respaldo y restauración de datos.

Los datos se guardan solo en el dispositivo. La app es una guía y no reemplaza a un médico ni a un nutricionista.
