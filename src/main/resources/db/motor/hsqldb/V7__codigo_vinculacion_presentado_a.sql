-- Variante HSQLDB de V7 (misma versión, mismo resultado que la de
-- db/motor/postgresql): HSQLDB no acepta varias acciones en un único
-- ALTER TABLE, así que la columna y su clave foránea van en dos
-- sentencias. El resto de las migraciones es común a los dos motores
-- (db/migration) gracias al modo de compatibilidad PostgreSQL de HSQLDB.
ALTER TABLE codigo_vinculacion
    ADD COLUMN presentado_a BIGINT;

ALTER TABLE codigo_vinculacion
    ADD CONSTRAINT fk_codigo_vinculacion_presentado
        FOREIGN KEY (presentado_a) REFERENCES usuario (id);
