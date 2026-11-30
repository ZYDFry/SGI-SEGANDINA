# Diseño de interfaces

Nota: este archivo se basa en el "Prompt Maestro para Generación de UI" y el documento del proyecto. Si cambias algo en Figma, actualiza este archivo.

## Estilo

- Corporativo, que inspire confianza y evite fatiga visual.
- Azul marino `bg-blue-900` para componentes principales (sidebar, encabezados, botones primarios).
- Gris pizarra `bg-slate-100` para fondos.
- Rojo `text-red-600` para alertas de seguridad y botones críticos.
- Colores de gravedad (propuesto): Baja verde, Media amarillo, Alta naranja, Crítica rojo.
- Tailwind CSS; componentes reutilizables (botón, tarjeta KPI, tabla, selector rápido).

## Rutas y acceso por rol

| Ruta | Pantalla | Roles | RF |
|---|---|---|---|
| `/login` | Login | público | RF-01 |
| `/incidencias/nueva` | Formulario de registro (Mobile-First) | Vigilante, Administrador | RF-03 |
| `/incidencias/mias` | Mis incidencias: las registradas por el usuario de la sesión, con corrección durante 15 minutos (Mobile-First) | Vigilante, Administrador | RF-04, RF-03 |
| `/incidencias/[id]` | Detalle del caso: el hecho, su estado, el historial de estados y las acciones (se llega desde el historial) | Administrador, Supervisor (cualquiera); Vigilante (solo las suyas, sin acciones) | RF-10 |
| `/dashboard` | Dashboard gerencial (Desktop) | Administrador, Supervisor | RF-05, RF-07 |
| `/despliegue/[idZona]` | Despliegue de una zona: personal, carga, reasignación y coberturas temporales (se llega desde el dashboard) | Administrador, Supervisor | RF-07, RF-02 |
| `/historial` | Historial de incidencias con filtros y exportación | Administrador, Supervisor | RF-04, RF-06 |
| `/historial/auditoria` | Pestaña de auditoría del historial | Administrador | RF-08 |
| `/personal` | Gestión de personal | Administrador | RF-02 |
| `/catalogos` | Catálogos: pestaña Zonas | Administrador | RF-09 |
| `/catalogos/tipos-evento` | Catálogos: pestaña Tipos de evento | Administrador | RF-09 |
| `/catalogos/niveles-gravedad` | Catálogos: pestaña Niveles de gravedad | Administrador | RF-09 |
| `/roles-permisos` | Roles y permisos: matriz informativa de lo que puede hacer cada rol | Administrador | RF-01, RF-02 |
| `/mi-contrasena` | Cambiar mi contraseña (voluntario) | Administrador, Supervisor, Vigilante | RF-02 |
| `/cambiar-contrasena` | Cambio obligatorio de la contraseña temporal (sin menú) | Cualquier rol con contraseña temporal | RF-01 |

Tras el login: Vigilante a `/incidencias/nueva`; Administrador y Supervisor a `/dashboard`. Las rutas verifican el rol también al escribirlas en la barra: con otro rol se redirige a la pantalla de inicio.

### Menú de navegación por rol

- El menú muestra solo las opciones permitidas para el rol, cada una con su ícono (SVG en línea) y agrupadas bajo
  títulos: **Gestión** (Dashboard, Historial, Registrar incidencia, Mis incidencias), **Administración** (Auditoría, Personal,
  Catálogos; solo el Administrador) y **Mi cuenta** (Cambiar mi contraseña). Supervisor: Dashboard e Historial;
  Vigilante: Registrar incidencia y Mis incidencias.
- El encabezado muestra el título de la pantalla actual (el nombre de la opción activa) y debajo el usuario y su rol.
- Escritorio (`lg`, desde 1024 px): barra lateral fija con la marca, los íconos y los grupos; la opción de la
  pantalla actual va resaltada y con `aria-current="page"` (en `/historial/auditoria` se marca "Auditoría", no
  "Historial"). "Cerrar sesión" está en el encabezado.
- Tablet y celular (`< lg`), Administrador y Supervisor (y el Vigilante desde 640 px): botón "Menú" (ícono y texto,
  `aria-expanded`, `aria-controls`) que abre un panel deslizable con los mismos grupos; en "Mi cuenta" incluye
  "Cerrar sesión". Al abrir, el foco va al primer enlace y Tab no sale del panel; se cierra al elegir una opción,
  con Escape, con ✕ o tocando fuera, y el foco vuelve al botón "Menú".
- Vigilante en el celular (`< sm`, menos de 640 px): barra inferior fija con ícono y texto: "Registrar",
  "Mis incidencias" y "Mi cuenta". La opción actual va marcada (`aria-current="page"`). "Mi cuenta"
  abre una hoja con "Cambiar mi contraseña" y "Cerrar sesión" (Escape o tocar fuera la cierran). El botón fijo
  "Registrar incidencia" queda por encima de la barra.
- En el celular, "Cerrar sesión" no está en el encabezado: está dentro de "Mi cuenta" (panel o barra inferior).

## Pantallas

### 1. Login
- Formulario centrado con DNI y contraseña.
- DNI numérico de 8 dígitos; mensaje de error genérico.
- "Validación visual de roles": el menú y la redirección dependen del rol devuelto por el backend.

### 2. Registro de incidencias (estricto Mobile-First)
- Pensado para el vigilante en campo, una mano, pantalla pequeña.
- Zona según el rol (al abrir, el formulario vuelve a leer el usuario con `GET /api/auth/yo`):
  - Vigilante: título "Zona asignada" y una tarjeta de solo lectura con el nombre de la zona y, debajo, el distrito, sin selector; se registra en esa zona. Sin
    zona asignada o con la zona inactiva, la tarjeta muestra el aviso ("No tienes una zona asignada; avisa al
    Administrador." / "Tu zona asignada está inactiva; avisa al Administrador.") y el botón de registro queda
    desactivado con el motivo debajo.
  - Vigilante con una cobertura temporal vigente: título "Zona que cubres", aviso "Cubres temporalmente: <zona> hasta
    <fecha y hora>. Después vuelves a tu zona asignada." y la tarjeta con la zona cubierta; se registra en ella.
  - Administrador: desplegable con búsqueda de las zonas activas (su propia zona, si tiene, primero con "Tu zona").
- Selectores rápidos como botones para Tipo de evento y Nivel de gravedad (los de gravedad con color).
- Campo de descripción y botón de registro grande y destacado.
- Confirmación visible al guardar, con el enlace "Ver mis incidencias", y formulario listo para otro registro.

### 2.1 Mis incidencias (`/incidencias/mias`, Mobile-First)
- Vigilante y Administrador: las incidencias que registró el usuario de la sesión (el backend lo toma del token), de
  la más reciente a la más antigua. El Supervisor no la tiene (no registra).
- Selector de periodo común (por defecto "30 días"; "Personalizado" con desde y hasta validados) y paginación en el
  servidor. Botón "Registrar incidencia" para volver al formulario.
- Celular (`< sm`): una tarjeta por incidencia con tipo, zona, fecha y la insignia de gravedad; desde `sm`: tabla con
  Fecha, Zona, Tipo y Gravedad (sin columna Usuario). "Ver detalle" despliega la descripción, el número, cuándo se
  guardó en el sistema y la ubicación de la zona.
- Estados de carga, error con "Reintentar" y "No registró incidencias en este periodo."
- Corrección por el autor (RF-03): mientras dura el plazo (15 minutos desde que se guardó, campo `editableHasta`),
  cada incidencia muestra "Corregir (quedan mm:ss)" junto a "Ver detalle"; al llegar a cero desaparece sin recargar.
  Abre el modal "Corregir incidencia N.° …" con el formulario del registro y sus validaciones, cargado con los valores
  de la incidencia; el Vigilante ve la zona fija; la fecha registrada se conserva salvo "Cambiar fecha y hora". Botones
  "Cancelar" y "Guardar corrección"; los rechazos del backend (por ejemplo, plazo vencido) se muestran dentro del
  modal. Al guardar se cierra y aparece "Incidencia N.° … corregida".
- Estado del caso (RF-10): cada tarjeta muestra, bajo la gravedad, la insignia del estado actual (Registrada, En
  atención, Resuelta o Cerrada) y la tabla tiene la columna "Estado". "Ver detalle" agrega "Seguimiento del caso": la
  línea de tiempo del historial de estados, de solo lectura.

### 2.2 Detalle del caso (`/incidencias/[id]`, RF-10)
- Se llega con "Abrir caso" desde el historial; el Vigilante puede abrir solo las suyas (otra muestra "La incidencia
  no existe"). El menú marca "Historial" (o "Mis incidencias" para el Vigilante). "← Volver" regresa a la pantalla
  anterior con sus filtros.
- Encabezado "Caso N.° …" con la insignia del estado actual; datos del hecho (fecha y hora, zona, tipo, gravedad,
  registrado por) y la descripción.
- "Acciones" (solo Administrador y Supervisor): un botón por transición permitida desde el estado actual, según la
  API: "Atender" (Registrada → En atención), "Resolver" (En atención → Resuelta), "Cerrar" (Resuelta → Cerrada) y
  "Reabrir" (Resuelta o Cerrada → En atención).
- Cada botón abre un modal "<Acción> caso N.° …" con el subtítulo "De <estado> a <estado>": "Comentario" (al reabrir,
  "Motivo de la reapertura") de 10 a 1000 caracteres con contador y, al resolver, "Resultado" con botones (Atendida,
  Falsa alarma, Duplicada, Derivada). Los avisos van debajo de cada campo con los textos del backend ("Este campo es
  obligatorio", "El comentario debe tener al menos 10 caracteres", "Es obligatorio al pasar a Resuelta"). Si otro
  usuario cambió el caso entre medio, el rechazo aparece arriba con "Actualizar caso". Al guardar se cierra y aparece
  "Caso pasado a <estado>.".
- "Historial de estados": línea de tiempo del registro inicial al último cambio, con la insignia del estado nuevo,
  "De … a …" (o "Reabierta: de … a …"), fecha y hora, quién lo hizo, el resultado y el comentario o motivo.
- Insignias de estado con texto y colores propios, distintos de los de gravedad: Registrada celeste, En atención
  violeta, Resuelta turquesa y Cerrada gris.

### 3. Dashboard gerencial (Desktop)
- Barra lateral de navegación con íconos y grupos (en tablet y móvil se abre con el botón "Menú").
- Barra de filtros global: selector de periodo común (Hoy, 7 días, 30 días, Mes actual, Año actual y Personalizado
  con dos calendarios) y listas de zona, gravedad, tipo de evento y "Estado actual" (RF-10). Con un estado elegido
  aparece la advertencia "Solo incidencias que hoy están …: cuenta el estado actual del caso, no el que tenía en el
  periodo". Afecta a los KPI, las barras, el anillo, la
  serie y la tabla de carga por zona; la tarjeta "Vigilantes desplegados" no usa filtros. Las listas incluyen las
  zonas, tipos y niveles inactivos al final, marcados "(inactiva)" o "(inactivo)" (lo mismo en el historial).
- Debajo del título, la indicación "Haz clic en un gráfico para filtrar. Quita los filtros con × o con Quitar
  filtros".
- Barra de filtros activos justo encima de los KPI y los gráficos, siempre visible y fija arriba al desplazar en
  pantallas grandes (`lg`): un chip por filtro (periodo solo si no es "30 días") con "×" para quitarlo y el botón
  "Quitar filtros" (vuelve a los últimos 30 días sin filtros) cuando hay al menos uno. Sin filtros dice "Mostrando
  todo". Cada cambio se anuncia a los lectores de pantalla con una región `aria-live`.
- Botón "Ver en historial": abre `/historial` con los mismos filtros.
- Tarjetas KPI arriba: incidencias de hoy, del periodo (con "▲ n % vs. periodo anterior" en rojo o "▼ n %" en
  verde; el periodo anterior y su total aparecen al pasar el puntero), vigilantes desplegados (enlace a la zona
  filtrada o a la tabla de carga) y una por nivel de gravedad con su color.
- Los KPI y gráficos de volumen van bajo el título "Lo que ocurrió" (cuántas incidencias hubo, en cualquier estado).
- Gráfico de barras (incidencias por zona), anillo (por tipo de evento) y serie por tiempo (línea o barras, por día,
  semana o mes); tabla "Despliegue y carga por zona" (Zona · Vigilantes activos · Incidencias · Inc. por
  vigilante), ordenable con un clic en cada encabezado, con las zonas sin vigilantes en rojo y cada zona como enlace
  a su pantalla de despliegue.
- Filtrado cruzado: clic en una barra de zona, un sector del anillo (o su leyenda) o una tarjeta de gravedad aplica
  ese filtro a todo el panel. Cada gráfico sigue mostrando todas sus opciones (no se filtra a sí mismo) con la
  elegida resaltada y las demás atenuadas; la tarjeta elegida queda con borde. Con el teclado, cada gráfico tiene
  debajo una tabla con un botón "Filtrar por …" por fila que se hace visible al recibir el foco.
- Aviso en el encabezado de cada gráfico filtrado por otro (barras, anillo y serie): "Filtrado por Zona: … · Ver
  todo", uno por filtro (también "Estado actual: …"); "Ver todo" quita ese filtro.
- Sección "Atención de casos" (RF-10), entre la serie y la tabla de carga, con los datos de `/api/dashboard/gestion`:
  tarjetas "Pendientes ahora" (de cualquier fecha), "Registradas sin atender", "En atención" y "Resueltas sin cerrar"
  (las tres últimas, con el color de su estado, aplican o quitan el filtro "Estado actual" al hacer clic); del periodo,
  "Cerradas en el periodo", "Reaperturas en el periodo" (con la tasa de reapertura), "Hasta la primera atención" y
  "Hasta la resolución" (medianas) y "Resolución promedio", en horas o, desde 48 h, en días; y las barras "Antigüedad
  de los pendientes" (Menos de 24 h, 1 a 3 días, 3 a 7 días, Más de 7 días). La sección no usa el filtro de estado y
  lo avisa cuando hay uno.
- Formas de quitar un filtro: "×" de su chip, "Quitar filtros" (todos), "Ver todo" del aviso, otro clic en la misma
  barra, sector o tarjeta, clic en un espacio vacío del gráfico (a la derecha de una barra, o el centro y las
  esquinas del anillo), Escape con el foco en el dashboard (todos; no actúa dentro de campos ni selectores) y
  "Atrás" del navegador.
- Los filtros viven en la URL (`?periodo=&desde=&hasta=&idZona=&idTipoEvento=&idNivelGravedad=&estado=`): un enlace copiado
  abre el panel con los mismos filtros y "Atrás" deshace el último cambio. Un valor no válido se ignora.
- Estados de carga y error en cada gráfico; refresco automático cada 60 s.

### 3.1 Despliegue de una zona (`/despliegue/[idZona]`, Desktop y tablet)
- Encabezado con "← Volver al dashboard", nombre de la zona con su estado, ubicación, referencia y descripción; el
  menú marca "Dashboard".
- Selector de periodo y chips de los filtros llegados del dashboard (tipo y gravedad).
- Tres KPI: incidencias del periodo, vigilantes activos en la zona efectiva (rojo si es 0; debajo, "n en cobertura
  temporal" si hay) e incidencias por vigilante.
- "Por zona asignada": nombre y estado (Activo / Inactivo) de cada vigilante cuya zona asignada es esta; si cubre otra
  zona, la marca "Cubriendo <zona> hasta <fecha>". Cada activo tiene "Mover a otra zona"; arriba, "Asignar vigilante
  de otra zona" (desactivado si la zona está inactiva, con un aviso).
- "En cobertura temporal": quienes cubren esta zona, vigentes y programados, con la etiqueta Vigente / Programada,
  "desde → hasta", su zona asignada y el motivo, y "Cancelar" (confirmación "¿Cancelar la cobertura de … en …?" que
  dice a qué zona vuelve y que la cobertura queda registrada como cancelada). Arriba, "Asignar cobertura temporal"
  (desactivado si la zona está inactiva): diálogo con el vigilante (activos de otras zonas, con su zona asignada o la
  que cubren), "Desde" (por defecto, ahora), "Hasta" (ayuda "Máximo 31 días. A esa hora vuelve a su zona asignada.")
  y "Motivo" con contador; los avisos van debajo de cada campo con las mismas reglas del backend y los rechazos de la
  API (p. ej. una cobertura que se cruza con otra) aparecen bajo su campo.
- Reasignación en dos pasos: diálogo con un selector con búsqueda (zonas activas distintas de la actual, o vigilantes
  activos de otras zonas con su zona actual), aviso "Elige una zona" / "Elige un vigilante" debajo del campo si se
  continúa sin elegir, y confirmación "¿Mover a … de … a …?" que avisa que las incidencias ya registradas se quedan
  en la zona de origen. Al terminar, mensaje de éxito y lista y carga actualizadas.
- "Incidencias recientes": las 5 más recientes del periodo (fecha y hora, tipo, gravedad, registrado por) y "Ver en
  historial", que abre el historial filtrado por la zona y el periodo.

### 4. Historial de incidencias y auditoría
- Tabla con columnas: Fecha, Zona, Tipo, Gravedad, Estado (insignia del estado actual del caso) y Usuario. En cada
  fila, "Abrir caso" (lleva al detalle del caso) y "Ver detalle" (descripción).
- Filtros arriba: periodo, zona, gravedad, tipo de evento y estado actual (con la misma advertencia del dashboard);
  debajo, la barra de chips de los filtros activos con "×" y "Quitar filtros"; paginación.
  Los filtros se leen y se escriben en la URL con los mismos parámetros que el dashboard, así "Ver en historial" y
  los enlaces compartidos abren el historial ya filtrado; al cambiar un filtro se vuelve a la primera página.
- Botones "Exportar Excel" y "Exportar PDF" que usan los filtros vigentes.
- Pestaña "Auditoría" (`/historial/auditoria`, solo Administrador) con filtros por periodo, acción y DNI y el detalle
  de cada registro en texto legible.

### 5. Gestión de personal (panel Administrador)
- Tabla: nombre, DNI, Rol, Zona asignada, Estado, con búsqueda por DNI o nombre, filtros de rol, zona y estado y paginación.
- Botón "+ Agregar personal" (modal): DNI, nombres, apellidos, rol, zona (obligatoria para el Vigilante) y una contraseña
  temporal con confirmación; el formulario aclara que el usuario deberá cambiarla en su primer ingreso.
- Acciones por fila: Editar, Reasignar zona, Restablecer contraseña (nueva temporal con confirmación) y
  Activar/Desactivar con confirmación. En la propia fila no se puede desactivar, restablecer la contraseña ni cambiar el rol.

### 6. Catálogos (panel Administrador)
- Pestañas: Zonas, Tipos de evento y Niveles de gravedad.
- Zonas: filtros por nombre, departamento → provincia → distrito (en cascada), estado y texto libre; crear y editar
  (departamento, provincia, distrito, referencia y descripción) y activar/desactivar. Al desactivar avisa cuántos
  vigilantes activos siguen asignados y que dejan de contarse en el despliegue hasta cambiarles la zona.
- Tipos de evento: crear, renombrar y activar/desactivar; "Otro" no se puede renombrar.
- Niveles de gravedad: editar nombre y orden; si el orden lo tiene otro nivel, se intercambian.

### 6.1 Roles y permisos (`/roles-permisos`, panel Administrador)
- Opción "Roles y permisos" del grupo Administración del menú (después de Catálogos). Solo lectura: no cambia ningún
  permiso y no llama a la API; describe las reglas que la API aplica en cada petición.
- Encabezado con el aviso "Solo informativo" y una leyenda de cuatro estados, cada uno con texto además del color:
  **Sí** (verde), **Con condición** (ámbar, con la condición debajo) y **No** (gris: la API responde 403). La leyenda
  solo muestra los estados que usa alguna fila; **Planificado** (azul con borde punteado) se reserva para una función
  anunciada que aún no existe, y hoy ninguna fila lo usa.
- Una tarjeta por módulo: Registrar incidencias (registrar y corregir la propia), Mis incidencias, Historial,
  Dashboard y despliegue, Reportes, Gestión de casos (ver el detalle, cambiar el estado y ver los indicadores), Reasignar zonas, Usuarios, Contraseñas (propia y
  de otro usuario), Catálogos (gestionar, leer activos, leer con inactivos) y Auditoría.
- Desde 640 px, cada tarjeta es una tabla con las columnas Acción, Administrador, Supervisor y Vigilante; bajo cada
  acción, en texto pequeño, la ruta de la API que la cubre. En el celular, cada acción es un bloque con los tres
  roles uno debajo de otro, sin desplazamiento horizontal.
- El Supervisor y el Vigilante no ven la opción; si abren la ruta, vuelven a su pantalla de inicio.

### 7. Cambiar mi contraseña
- Contraseña actual, nueva (8 a 72, distinta de la actual) y confirmación. Al guardar, la sesión sigue abierta y se
  muestra la confirmación. Es el mismo formulario del cambio obligatorio de la contraseña temporal.

## Responsive

El documento del proyecto incluye una ilustración de "Diseño Responsive". Reglas: formulario del vigilante pensado desde móvil hacia arriba; dashboard, historial, personal y catálogos pensados para escritorio, utilizables en tablet; los formularios de
personal y catálogos se abren en un modal que en el celular ocupa toda la pantalla. Navegación: barra lateral desde
`lg`, panel deslizable con "Menú" por debajo de `lg` y, para el Vigilante en el celular (`< sm`), barra inferior fija.
