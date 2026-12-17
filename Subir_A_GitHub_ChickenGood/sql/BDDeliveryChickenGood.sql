-- Base de datos del Sistema de Ventas Delivery - Chicken Good (SQL Server)
IF DB_ID('BDDeliveryChickenGood') IS NULL
    CREATE DATABASE BDDeliveryChickenGood;
GO
USE BDDeliveryChickenGood;
GO

CREATE TABLE Productos (
    IdProducto INT IDENTITY(1,1) PRIMARY KEY,
    Nombre     VARCHAR(80)   NOT NULL,
    Categoria  VARCHAR(40)   NOT NULL,
    Precio     DECIMAL(10,2) NOT NULL,
    Stock      INT           NOT NULL DEFAULT 0
);

CREATE TABLE Clientes (
    IdCliente INT IDENTITY(1,1) PRIMARY KEY,
    Nombre    VARCHAR(80)  NOT NULL,
    Telefono  VARCHAR(15)  NOT NULL,
    Direccion VARCHAR(150) NOT NULL
);

CREATE TABLE Repartidores (
    IdRepartidor INT IDENTITY(1,1) PRIMARY KEY,
    Nombre       VARCHAR(80) NOT NULL,
    Telefono     VARCHAR(15) NOT NULL,
    Estado       VARCHAR(15) NOT NULL DEFAULT 'Disponible'  -- Disponible / En ruta
);

CREATE TABLE Pedidos (
    IdPedido     INT IDENTITY(1,1) PRIMARY KEY,
    Fecha        DATETIME      NOT NULL DEFAULT GETDATE(),
    IdCliente    INT           NOT NULL REFERENCES Clientes(IdCliente),
    IdRepartidor INT           NULL REFERENCES Repartidores(IdRepartidor),
    Total        DECIMAL(10,2) NOT NULL,
    Estado       VARCHAR(20)   NOT NULL DEFAULT 'Pendiente' -- Pendiente / En camino / Entregado / Cancelado
);

CREATE TABLE DetallePedido (
    IdDetalle  INT IDENTITY(1,1) PRIMARY KEY,
    IdPedido   INT           NOT NULL REFERENCES Pedidos(IdPedido),
    IdProducto INT           NOT NULL REFERENCES Productos(IdProducto),
    Cantidad   INT           NOT NULL,
    Precio     DECIMAL(10,2) NOT NULL,
    Subtotal   DECIMAL(10,2) NOT NULL
);

CREATE TABLE Usuarios (
    IdUsuario INT IDENTITY(1,1) PRIMARY KEY,
    Nombre    VARCHAR(80)  NOT NULL,
    Usuario   VARCHAR(40)  NOT NULL UNIQUE,
    ClaveHash VARCHAR(200) NOT NULL,
    Rol       VARCHAR(20)  NOT NULL DEFAULT 'OPERADOR' CHECK (Rol IN ('SUPERADMIN', 'ADMIN', 'OPERADOR')),
    Activo    BIT          NOT NULL DEFAULT 1,
    ExpiraEn  DATETIME     NULL, -- NULL = acceso permanente; con fecha = permiso temporal (periodo de prueba)
    CreadoEn  DATETIME     NOT NULL DEFAULT GETDATE()
);

CREATE TABLE LicenciaSistema (
    IdLicencia  INT          PRIMARY KEY CHECK (IdLicencia = 1),
    Modo        VARCHAR(20)  NOT NULL DEFAULT 'PERMANENTE' CHECK (Modo IN ('PERMANENTE', 'PRUEBA')),
    FechaInicio DATETIME     NOT NULL DEFAULT GETDATE(),
    FechaFin    DATETIME     NULL,
    Observacion VARCHAR(150) NULL
);
GO

INSERT INTO Productos (Nombre, Categoria, Precio, Stock) VALUES
('Pollo a la brasa 1/4',  'Pollos',  14.00, 50),
('Pollo a la brasa 1/2',  'Pollos',  27.00, 40),
('Pollo a la brasa entero','Pollos', 52.00, 30),
('Salchipapa',            'Extras',  10.00, 40),
('Chaufa de pollo',       'Platos',  12.00, 30),
('Ensalada familiar',     'Extras',   8.00, 25),
('Gaseosa 1.5 L',         'Bebidas',  8.00, 60),
('Chicha morada 1 L',     'Bebidas',  7.00, 30);

INSERT INTO Clientes (Nombre, Telefono, Direccion) VALUES
('Juan Pérez',  '987654321', 'Jr. Lima 123, Nueva Cajamarca'),
('María López', '912345678', 'Av. Marginal 456, Nueva Cajamarca');

INSERT INTO Repartidores (Nombre, Telefono) VALUES
('Carlos Ramírez', '955111222'),
('Luis Torres',    '955333444');

-- Super Administrador inicial (usuario: superadmin / contraseña inicial: SuperAdmin123!)
INSERT INTO Usuarios (Nombre, Usuario, ClaveHash, Rol, Activo, ExpiraEn) VALUES
('Super Administrador', 'superadmin', 'PBKDF2$65536$9LNhcv/cU/3Y1ipP+0AKRg==$UBnVfTSgaMtsu+nhgAGY6ydOG6mKo+Uh3p7bf6TNAs4=', 'SUPERADMIN', 1, NULL);

INSERT INTO LicenciaSistema (IdLicencia, Modo, FechaInicio, FechaFin, Observacion) VALUES
(1, 'PERMANENTE', GETDATE(), NULL, 'Licencia completa');
GO
