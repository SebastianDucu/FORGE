# Cómo publicar FORGE en Google Play

## Lo que ya está listo en el proyecto
- `google-play/ficha-de-la-tienda.md`: nombre, descripción breve y descripción completa.
- `google-play/graficos/icono-512.png` y `google-play/graficos/grafico-destacado-1024x500.png`.
- `google-play/capturas/`: 5 capturas de 1080 x 1920.
- `google-play/politica-privacidad.html`: política de privacidad. Debe estar en una dirección pública (ver paso 5).
- Compilación firmada de AAB por GitHub Actions o Android Studio.

## 1. Crea tu cuenta de desarrollador
Regístrate en play.google.com/console. Google cobra un pago único de registro y pide verificar tu identidad.

## 2. Crea tu llave de firma (una sola vez, guárdala muy bien)
En una terminal con Java instalado:
```
keytool -genkey -v -keystore forge.jks -keyalg RSA -keysize 2048 -validity 10000 -alias forge
```
Si pierdes este archivo o su contraseña, no podrás publicar actualizaciones.

## 3. Compila el AAB firmado
**Opción A, Android Studio:** Build > Generate Signed App Bundle / APK > Android App Bundle, y elige `forge.jks`.

**Opción B, en tu computador por línea de comandos:** crea `android/keystore.properties` (no lo subas a GitHub):
```
storeFile=/ruta/a/forge.jks
storePassword=TU_CONTRASEÑA
keyAlias=forge
keyPassword=TU_CONTRASEÑA
```
y ejecuta `./gradlew bundleRelease`.

**Opción C, GitHub Actions:** en tu repositorio ve a Settings > Secrets and variables > Actions y crea:
- `FORGE_KEYSTORE_BASE64`: el contenido de `base64 -w0 forge.jks`
- `FORGE_KEYSTORE_PASSWORD`, `FORGE_KEY_ALIAS` (forge) y `FORGE_KEY_PASSWORD`

Al subir cambios, en Actions aparece `FORGE-google-play` con el archivo `app-release.aab`.

## 4. Crea la app en Play Console
Crear app > nombre "FORGE: Gym, Rutinas y Dieta", idioma español, app gratuita. Copia los textos de `ficha-de-la-tienda.md` y sube los gráficos y capturas.

## 5. Política de privacidad
Publica `politica-privacidad.html` en una dirección pública (por ejemplo GitHub Pages o el artifact que te compartí, hecho público) y pega la dirección en Play Console. Antes cambia `[tu correo de contacto]` por tu correo real.

## 6. Formularios obligatorios
- **Seguridad de los datos:** la app recopila información de salud y actividad física (Health Connect, opcional), información personal (nombre, opcional en la nube) y fotos (solo en el teléfono, no se recopilan). Los datos se cifran en tránsito, no se comparten con terceros para publicidad y el usuario puede pedir que se borren.
- **Health Connect:** Play Console te pedirá el formulario de declaración de Health Connect. Indica que lees pasos, calorías activas, frecuencia cardíaca, peso y sueño para mostrar la actividad diaria, calcular las calorías de cada entreno con el pulso y mostrar el progreso.
- **Lectura en segundo plano:** la app pide `READ_HEALTH_DATA_IN_BACKGROUND` solo para el aviso de las 19:30 que te dice cuántos pasos te faltan. Si Google no la aprueba, quítala del manifiesto: todo lo demás funciona igual y el aviso usará el podómetro del teléfono.
- **Clasificación de contenido:** responde el cuestionario (sin violencia ni contenido sensible).
- **Público objetivo:** mayores de 18 años, o de 13 en adelante si aceptas las reglas para familias.
- **Permisos de alarmas exactas:** la app usa `SCHEDULE_EXACT_ALARM` para avisar el fin del descanso entre series. Si Google lo rechaza, quita ese permiso del manifiesto: el aviso seguirá funcionando con unos segundos de diferencia.

## 7. Pruebas y lanzamiento
Sube el AAB a **Prueba interna**, instálalo en tu teléfono y revisa todo. Las cuentas personales nuevas deben hacer una **prueba cerrada con al menos 12 personas durante 14 días** antes de publicar en producción. Después pasa a **Producción** y envía a revisión (suele tardar de 1 a 7 días).

## Suscripción (opcional, más adelante)
Para cobrar una suscripción premium hace falta integrar Google Play Billing. Es un paso aparte que se puede agregar cuando la app tenga usuarios.
