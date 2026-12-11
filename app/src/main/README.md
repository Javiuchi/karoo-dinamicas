# Dinámicas de Ciclismo para Hammerhead Karoo (v1.0 — Primera versión de prueba)

Extensión para **Hammerhead Karoo** enfocada en **dinámicas de ciclismo** mediante lectura **ANT+**: **Fase de Potencia (Power Phase — FP)**, **Fase de Potencia Pico (P)**, **PCO (Platform Center Offset)** y **posición (Sentado / De pie)**, con registro de actividades y escritura en campos FIT.

> **Estado:** Primera versión (`v1.0`) orientada a pruebas en condiciones reales. Si detectas cualquier comportamiento extraño o mejora, ¡bienvenido cualquier reporte!

---

## Cómo funciona (esquema de conexión)

```mermaid
flowchart LR
    P["Pedales / Medidor de potencia"] -->|Bluetooth BLE| K["Hammerhead Karoo<br/>(Potencia, cadencia, balance)"]
    P -->|ANT+ Dinámicas| E["Extensión Dinámicas Karoo<br/>(FP, Pico P, PCO, Posición)"]
    E --> UI["Campos en pantalla +<br/>Avisos fuera de rango"]
    E --> FIT["Registro de actividad +<br/>Campos FIT"]