# Cómo activar la cuenta en la nube y el ranking en la app Android

La versión web publicada en Claude ya guarda tu progreso en tu cuenta de Claude. La app Android usa Firebase, el servicio gratuito de Google, y necesitas configurarlo una vez:

1. Entra a console.firebase.google.com y crea un proyecto llamado FORGE (puedes desactivar Analytics).
2. En **Compilación > Authentication > Comenzar**, activa el método **Correo electrónico/contraseña**.
3. En **Compilación > Firestore Database > Crear base de datos**, elige la ubicación más cercana (por ejemplo `southamerica-east1`) y modo de producción.
4. En la pestaña **Reglas** de Firestore pega esto y publica:
```
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /users/{uid}/parts/{part} {
      allow read, write: if request.auth != null && request.auth.uid == uid;
    }
    match /ranking/{uid} {
      allow read: if request.auth != null;
      allow write: if request.auth != null && request.auth.uid == uid;
    }
  }
}
```
5. En **Configuración del proyecto > Tus apps**, agrega una app **Web** (el ícono `</>`). Copia los valores `apiKey`, `authDomain`, `projectId` y `appId`.
6. Pégalos en `android/app/src/main/assets/www/firebase-config.js` y vuelve a compilar la APK.

Listo: en Perfil > Cuenta y nube aparecerá el formulario para crear cuenta e iniciar sesión, y el ranking con amigos funcionará entre todas las personas que usen tu app.

El plan gratuito de Firebase (Spark) alcanza para miles de usuarios.
