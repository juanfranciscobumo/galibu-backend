package com.galibu.backend.sync;

/**
 * Versiones (timestamps) de los datos que el usuario puede estar viendo.
 *
 * La app las consulta con frecuencia mientras está en primer plano y solo
 * refresca la pantalla visible cuando cambia la versión del dominio que
 * corresponde. Son números opacos: al cliente solo le importa si cambiaron.
 */
public record SyncStateDto(
    long jobs,
    long chats,
    long professionals,
    long profile
) {
}
