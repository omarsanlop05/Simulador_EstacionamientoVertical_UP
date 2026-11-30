# Simulador Concurrente y Distribuido de Estacionamiento Multipiso

Proyecto Final — **Fundamentos de Programación en Paralelo**  
**Universidad Panamericana** | Profesor: Dr. Juan Carlos López Pimentel

---

## Descripción general

Simulador multipiso basado en arquitectura **Cliente–Servidor sobre sockets TCP (UTF-8)**.  
El sistema modela la operación simultánea de cuatro tipos de agentes (`Auto`, `Ciclista`, `Peatón` y `Guardia`), cada uno ejecutándose como un `Thread` independiente que sigue su flujo BPMN, compite por buffers locales del piso y solicita recursos globales al proceso Maestro.

### Arquitectura del sistema

* **Proceso Maestro (`src/servidor/`)**
  * Administra los recursos globales compartidos entre pisos: caseta vehicular de entrada (`CV`), caseta de salida (`CS`), caseta peatonal (`CP`), admisión/cupo por piso (`AP`) y cabina del elevador (`EC`).
  * Coordina la migración de vehículos entre pisos por rampa (`MIGRAR` / `RECIBIR`).
  * Recibe periódicamente la fotografía de escena (`SINCRONIZAR`) de cada piso y renderiza la interfaz gráfica, tablas individuales, totales de estados, ocupación de buffers y controles de simulación (velocidad, pausa y detención).
* **Procesos Piso (`src/cliente/` y `src/cliente/agentes/`)**
  * Cada piso corre como un proceso independiente (`cliente.MainPiso`) conectado de forma persistente al Maestro mediante `ClienteMaestroTCP`.
  * Administra recursos locales (`RecursosPiso`): calle del piso (`Q`), cubículos de autos (`Cu`), cubículos de bicicletas (`Cb`), zona de maniobra (`Mz`), sala de espera del elevador (`Ew`), conos de guardia (`Cn`), aforo peatonal (`Aforo`) y cruces peatonales (`Xwalk1` y `Xwalk2`).
  * Construye y envía el estado consolidado del piso (`FotoPiso`) para mantener consistencia en tiempo real entre hilos, tablas y gráficos.
* **Modelo compartido (`src/modelo/`)**
  * Define los estados BPMN (`EstadoBPMN`), la configuración (`ConfiguracionSimulador`), la serialización de escena (`Escena`), la clase base de agentes (`AgenteBase`) y las primitivas de sincronización (`CrucePeatonalMonitor`, buffers concurrentes).

---

## Requisitos previos

* **Java JDK 17 o superior** (`javac` y `java` disponibles en el `PATH`).
* Red local (`localhost` o LAN) con el puerto configurado del Maestro libre (por ejemplo, `5000`).

Verificación rápida:

```bash
java -version
javac -version
```

---

## Estructura del proyecto

```text
.
├── src/
│   ├── modelo/             # Estados BPMN, configuración, escena y primitivas concurrentes
│   ├── servidor/           # Servidor TCP maestro y administración de recursos globales
│   └── cliente/            # Manejo de la conexión del cliente TCP, así como las diferentes funciones que realiza cada agente
│       └── agentes/        # AgentePiso, AgenteAuto, AgenteCiclista, AgentePeaton, AgenteGuardia
├── config/                 # Archivos .conf de simulación
└── README.md
```

---

## Compilación

Compilar siempre con codificación **UTF-8** para preservar acentos y símbolos de la interfaz y consola.

### Windows (PowerShell)

```powershell
New-Item -ItemType Directory -Force -Path bin | Out-Null
$files = Get-ChildItem -Path src -Recurse -Filter *.java | ForEach-Object { $_.FullName }
javac -encoding UTF-8 -d bin $files
```

### Linux / macOS (Bash)

```bash
mkdir -p bin
javac -encoding UTF-8 -d bin $(find src -name "*.java")
```

---

## Ejecución

Levanta primero el **Maestro** y después los procesos **Piso** que quieras tener activos. `pisos` establece el límite de IDs que el Maestro puede asignar; el Piso 1 inicia los agentes sin esperar a que se conecten los demás pisos.
Puedes realizar configuraciones de los agentes y tiempo antes de conectar los pisos ya sea editando directamente el contenido del archivo .conf o accediendo a la pestaña `Configuración` desde la UI en la esquina superior derecha.  A su vez, si no das el archivo como argumento se abrirá una ventana de configuración inicial en la cual también podrás guardar los parámetros ingresados en esa ocasión (sobreescribirá el archivo simulador.config).

Nota: para poder ejecutar en una computadora separada, ambas deben de estar en la misma red, no tener bloqueos de firewall, el compilado debe ser con la misma versión de Java y en el archivo .conf o en la ventana de configuración el cliente debe poner la IP de la computadora que hace de servidor (revisar con `ifconfig` en Windows o `ifconfig` en Linux en cualquier consola).

### 1. Iniciar el proceso Maestro (Servidor + Interfaz Gráfica)

```bash
java -cp bin servidor.MainServidor simulador.conf
```

### 2. Iniciar cada proceso Piso (en terminales separadas)

Abre una terminal por cada piso que quieras iniciar (si `pisos=2`, puedes ejecutar el comando una o dos veces; el primer proceso registrado será el **Piso 1**, encargado de la entrada):

```bash
java -cp bin cliente.MainPiso simulador.conf
```

* El **Piso 1** libera sus agentes inmediatamente; no espera a que los demás procesos se conecten.
* La topología activa se actualiza con cada conexión o desconexión. Los vehículos que no encuentran cupo migran al siguiente piso activo.

---

## Parámetros del archivo de configuración (`.conf`)

| Parámetro | Descripción |
| :--- | :--- |
| `hostMaestro` / `puertoMaestro` | Dirección IP/host y puerto TCP del servidor Maestro. |
| `pisos` | Límite de IDs de piso que el Maestro puede asignar; no es una barrera de arranque. |
| `numAutos`, `numCiclistas`, `numPeatones`, `numGuardias` | Cantidad de agentes concurrentes por tipo. |
| `mCubiculosAuto`, `mCubiculosBici`, `mEsperaElevador`, `mConos` | Capacidades de los buffers locales por piso (`Cu`, `Cb`, `Ew`, `Cn`). |
| `timerCaseta`, `timerCirculacion`, `timerCruce`, `timerEstacionar`, `tElevador`, `timerConoGuardia` | Tiempos base de espera/operación (ms) en cada etapa BPMN. |
| `estanciaMin`, `estanciaMax` | Rango de permanencia aleatoria en la universidad (ms). |
| `factor` | Factor de velocidad de simulación en tiempo virtual (modificable en vivo desde el Maestro). |

---

## Protocolo TCP (Cliente ↔ Maestro)

| Comando | Dirección | Función |
| :--- | :--- | :--- |
| `REGISTRAR_PISO:<mCu>` | Piso → Maestro | Registra el piso y recibe su identificador (`PISO:<id>`). |
| `RECONECTAR_PISO:<id>` | Piso → Maestro | Reactiva el ID retenido por un proceso piso que reconecta. |
| `PISOS` | Piso → Maestro | Consulta cuántos pisos están conectados actualmente. |
| `PEDIR:<REC>` / `SOLTAR:<REC>` | Piso → Maestro | Solicita o libera recursos globales (`CV`, `CS`, `CP`, `AP`, `EC`). |
| `MIGRAR:<destino>,<reg>` | Piso → Maestro | Transfiere un agente (`tipo,id,fase,estancia`) al piso destino. |
| `RECIBIR` | Piso → Maestro | Recupera agentes que migraron hacia este piso. |
| `SINCRONIZAR:<escena>` | Piso → Maestro | Envía la escena y recibe control junto con la topología activa (piso de entrada, último piso y lista de IDs). |

---

## Solución de problemas comunes

* **No se registra un piso adicional**: revisa que `pisos` sea al menos el mayor ID que el Maestro necesita asignar.
* **Caracteres extraños en consola o GUI**: verificar que se compiló con `-encoding UTF-8` y se ejecutó con `-Dfile.encoding=UTF-8`.
* **Error de conexión al Maestro**: confirmar que el Maestro ya esté escuchando en `hostMaestro:puertoMaestro` y que el firewall local no bloquee el puerto.
