# RSU Reciclaje — App móvil

App Android del sistema de reciclaje del área de RSU — Escuela de Ingeniería de Sistemas y
Computación, USAT.

Tiene dos perfiles, según quién inicie sesión:

- **Conductor:** ve sus programaciones, inicia el recorrido, envía su ubicación GPS cada 5
  segundos mientras recorre y lo cierra con una observación.
- **Ciudadano:** se registra, elige su zona, ve las programaciones de su zona, sigue el camión en
  el mapa en tiempo real y califica el servicio.

La app no guarda datos propios: todo viene del API del backend Laravel (repositorio
[`rsu`](https://github.com/Whoisjonatan/rsu)), que debe estar levantado para usarla.

## Requisitos

- **Android Studio** reciente: el proyecto usa Android Gradle Plugin 9.1 y Gradle 9.3. Si al
  abrirlo pide actualizar Android Studio, hay que hacerlo. El JDK que trae Android Studio basta.
- **Android SDK 36** (Android Studio lo ofrece instalar al sincronizar).
- Un **emulador** o un celular con **Android 7.0 o superior** (API 24+).
- El **backend** funcionando en la PC (ver su README).

## Cómo levantar el proyecto

1. **Clonar** el repositorio:

   ```bash
   git clone https://github.com/Whoisjonatan/rsu-app.git
   ```

2. **Abrir** la carpeta `rsu-app` en Android Studio (*File › Open*) y esperar a que termine la
   sincronización de Gradle. La primera vez descarga Gradle y las dependencias, así que tarda
   unos minutos.

3. **Levantar el backend** en el puerto 8000, desde la carpeta del proyecto web:

   ```bash
   php artisan serve                  # para el emulador
   php artisan serve --host=0.0.0.0   # para un celular físico
   ```

   El puerto 8000 es obligatorio: la app apunta ahí. Abrir el panel en `http://rsu.test` con
   Laragon no sirve para la app.

4. **Crear un emulador** si no hay uno (*Device Manager › Create Virtual Device*), con una
   imagen de Android 7.0 o superior.

5. **Ejecutar** con el botón *Run* (▶). La app abre en la pantalla de inicio de sesión.

## Conectar con el servidor

La dirección del API está en
[`app/src/main/java/com/example/rsu_app/api/apiClient.java`](app/src/main/java/com/example/rsu_app/api/apiClient.java):

```java
public static final String BASE_URL = "http://10.0.2.2:8000/api/";
```

| Dónde corre la app | `BASE_URL` | Backend |
|--------------------|------------|---------|
| Emulador de Android Studio | `http://10.0.2.2:8000/api/` (viene así) | `php artisan serve` |
| Celular físico en la misma Wi-Fi | `http://IP-DE-LA-PC:8000/api/`, por ejemplo `http://192.168.1.20:8000/api/` | `php artisan serve --host=0.0.0.0` |

- `10.0.2.2` es la forma en que el emulador llega al `localhost` de la PC.
- La IP de la PC se ve con `ipconfig` (*Dirección IPv4*). Si el celular no conecta, hay que
  permitir el puerto 8000 en el firewall de Windows.
- La app usa `http` sin cifrar (`usesCleartextTraffic` en el manifiesto) porque el backend
  corre en local.

## Probar la app

### Cuentas

- **Conductor:** se crea en el panel web, en **Personal**, con la función *Conductor* y una
  contraseña. Entra a la app con su **DNI** y esa contraseña.
- **Ciudadano:** se registra desde la propia app (*Crear cuenta*) y elige su zona en el mapa.

Las cuentas de administrador y de supervisor del panel no entran a la app: es solo para
conductores y ciudadanos.

### Flujo del conductor

1. En el panel: crear una **programación** con fecha de hoy que tenga a ese conductor.
2. Todo el personal de la programación (conductor y ayudantes) marca su asistencia en
   `/marcacion`. Sin eso, la app no deja iniciar el recorrido.
3. En la app: abrir la programación e **iniciar el recorrido**. Desde ese momento la app envía la
   ubicación cada 5 segundos, aunque se salga de la app o se apague la pantalla (queda una
   notificación fija).
4. **Finalizar** con una observación opcional.

En el emulador, el GPS se simula desde *Extended Controls (⋯) › Location*: se puede fijar un
punto o reproducir una ruta. El recorrido aparece en vivo en el panel, en *Recorridos en vivo*.

### Flujo del ciudadano

1. Registrarse y elegir la zona (la app propone la más cercana si se da permiso de ubicación).
2. En *Programaciones*, abrir una de su zona y tocar **Ver recorrido en curso** para ver el camión
   en el mapa mientras el conductor recorre.
3. Cuando el recorrido termina, la app pregunta cómo fue el servicio. También se puede
   **calificar** después desde *Mis recorridos*.

## Permisos que pide

| Permiso | Para qué |
|---------|----------|
| Ubicación precisa | Registrar el trayecto del conductor y proponer la zona del ciudadano |
| Servicio en primer plano (ubicación) | Seguir enviando el GPS con la app en segundo plano |
| Notificaciones | La notificación fija mientras el recorrido está en curso (Android 13+) |
| Internet | Conectarse al API |

## Estructura

```
app/src/main/java/com/example/rsu_app/
  ├── loginActivity.java        Inicio de sesión con DNI; envía a cada perfil a su pantalla
  ├── MainActivity.java         Conductor: sus programaciones
  ├── SchedulingDetailActivity  Conductor: detalle, asistencia del personal e inicio
  ├── TrackingActivity          Conductor: recorrido en curso en el mapa
  ├── FinishRouteActivity       Conductor: cierre con observación
  ├── HistoryActivity           Conductor: historial de recorridos (y RouteDetailActivity)
  ├── RegisterActivity          Ciudadano: registro (y ZonePickerActivity para elegir zona)
  ├── CitizenActivity           Ciudadano: pestañas Programaciones, Mis recorridos y Perfil
  ├── CitizenSchedulingActivity Ciudadano: detalle de una programación de su zona
  ├── CitizenRouteActivity      Ciudadano: seguimiento en vivo y calificación
  ├── citizen/                  Fragments de las pestañas del ciudadano y el diálogo de calificación
  ├── tracking/                 Servicio en primer plano que registra el GPS cada 5 s
  ├── api/                      Retrofit: apiClient (BASE_URL) y apiService (endpoints)
  ├── model/                    Clases de las peticiones y respuestas del API
  └── util/                     Sesión (token), errores del API, mapas y utilidades de interfaz
```

## Tecnologías

| Capa | Herramienta |
|------|-------------|
| Lenguaje | Java 11 |
| Interfaz | Vistas XML + Material Components |
| API REST | Retrofit 2 + Gson, con token Bearer de Laravel Sanctum |
| Mapas | osmdroid + OpenStreetMap (sin API key) |
| GPS en segundo plano | Servicio en primer plano (`TrackingService`) |
