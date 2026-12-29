---
page: A4
orientation: portrait
margin: 25
mode: page
size: 12
lang: es
---

# dbdoc: documentación de bases de datos para DBeaver

Genera desde DBeaver:

- **Diccionario de Datos**
- **Documento Modelo Entidad-Relación (MER)**, narrativo o detallado, con modelo gráfico opcional

Salida en HTML (imprimible a PDF) y Word (.docx), en español, inglés, portugués, francés, alemán, italiano o chino.

## Instalación

Requiere DBeaver Community 26.3.1 (es la versión con la que se compiló).

1. En DBeaver: **Ayuda → Instalar nuevo software → Agregar**.
2. Ubicación: `https://ivanimatrix.github.io/dbeaver-dbdoc/`
3. Marca **Database Documentation**, continúa, acepta la licencia y reinicia.

El plugin no está firmado, por lo que DBeaver pedirá confirmar que confías en él.

Sin conexión a internet: descarga `dbdoc-site.zip` desde *Releases* y en el paso 1 usa **Archive** (Archivo) en lugar de la dirección.

## Uso

Conéctate, haz clic derecho sobre una base de datos, esquema o tablas y elige el documento.

## Motores

Usa los metadatos genéricos de DBeaver, para bases relacionales. No cubre MongoDB, Redis, Cassandra ni otras no relacionales. En PostgreSQL y SQL Server conviene generar por base de datos. El MER solo muestra relaciones con claves foráneas declaradas.

## Compilar

```
./build.sh /ruta/a/dbeaver     # solo el jar
./site.sh /ruta/a/dbeaver      # repositorio de instalación (docs/) y zip
```

En Windows usa Git Bash (`site.sh` requiere además el comando `zip`).

## Licencia

Apache 2.0.
