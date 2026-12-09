package com.cockpit406.diagnostic;

import java.io.IOException;

/**
 * Une requête LEXIA, une réponse (08/12/2026) : par câble USB (VciUsbProtocol) ou par la passerelle Bluetooth
 * PP406-LEXIA (BleLexiaGateway.Channel). Les deux donnent exactement les mêmes réponses et les mêmes erreurs.
 */
public interface LexiaChannel {
    /** Un échange complet ; une IOException rend la liaison inutilisable jusqu'à sa remise à zéro. */
    byte[] exchange(byte[] body) throws IOException;
    /** Vrai après une erreur : il faut une nouvelle liaison (nouvelle lecture, ou LEXIA rebranchée). */
    boolean needsRecovery();
    /** Relances « LEXIA occupée » de la dernière requête. */
    int lastBusyPolls();
    /** Temps passé côté USB dans la passerelle pour la dernière requête (ns) ; -1 en câble direct. */
    long lastGatewayUsbNanos();
}
