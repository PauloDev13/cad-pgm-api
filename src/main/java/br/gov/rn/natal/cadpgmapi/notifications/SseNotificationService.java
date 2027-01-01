package br.gov.rn.natal.cadpgmapi.notifications;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class SseNotificationService {
    // Substitui lista global por mapa indexado pelo ID do usuário (suporta múltiplas abas)
    private final Map<Integer, Set<SseEmitter>> emittersByUser = new ConcurrentHashMap<>();
    // Lista thread-safe para guardar todos os navegadores conectados
//    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    // Método que o Angular vai chamar para "sintonizar" na rádio
    public SseEmitter subscribe(Integer userId, String userName) {
        if (userId == null) {
            throw new IllegalArgumentException("O ID do usuário é obrigatório para assinar o stream SSE.");
        }
        // 0L significa que a conexão não tem timeout no lado do servidor
        SseEmitter emitter = new SseEmitter(0L);
        emittersByUser.computeIfAbsent(userId, id -> ConcurrentHashMap.newKeySet()).add(emitter);

        // Se o usuário fechar a aba do Angular, removemos ele da lista
        Runnable cleanup = () -> removeEmitter(userId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(e -> cleanup.run());

        // Envia evento inicial para liberar headers imediatamente através de proxies (ex.: Nginx)
        try {
            emitter.send(SseEmitter.event()
                    .name("connected")
                    .data("OK"));
            log.debug("SSE conectado para usuário id={}, userName={}", userId, userName);
        } catch (IOException | IllegalStateException e) {
            removeEmitter(userId, emitter);
        }

        return emitter;
    }

    /**
     * Envia um evento SSE direcionado exclusivamente para todas as abas/sessões ativas de um usuário.
     */
    public void sendToUser(Integer userId, String eventName, Object payload) {
        if (userId == null) {
            return;
        }
        Set<SseEmitter> userEmitters = emittersByUser.get(userId);
        if (userEmitters == null || userEmitters.isEmpty()) {
            return;
        }

        deadEmitters(userId, eventName, payload, userEmitters);
    }

    /**
     * Comentário SSE periódico (ignorado por listeners de eventos no browser) para evitar
     * queda silenciosa por timeout de proxy e limpar emitters órfãos.
     */
    @Scheduled(fixedRate = 25_000)
    public void sendHeartbeat() {
        emittersByUser.forEach((userId, userEmitters) -> {
            List<SseEmitter> deadEmitters = new ArrayList<>();
            for (SseEmitter emitter : userEmitters) {
                try {
                    emitter.send(SseEmitter.event().comment("heartbeat"));
                } catch (IOException | IllegalStateException e) {
                    deadEmitters.add(emitter);
                }
            }
            deadEmitters.forEach(dead -> removeEmitter(userId, dead));
        });
    }


    private void deadEmitters(Integer userId, String eventName, Object payload, Set<SseEmitter> userEmitters) {
        List<SseEmitter> deadEmitters = new ArrayList<>();

        for (SseEmitter emitter : userEmitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name(eventName)
                        .data(payload));
            } catch (IOException | IllegalStateException e) {
                deadEmitters.add(emitter);
            }
        }

        deadEmitters.forEach(dead -> removeEmitter(userId, dead));
    }

    /**
     * Mantém os contratos globais existentes ('pendentes-update' e 'servidores-changed') intactos.
     */
    private void broadcast(String eventName, Object data) {
        emittersByUser.forEach((userId, userEmitters) -> deadEmitters(userId, eventName, data, userEmitters));
    }

    private void removeEmitter(Integer userId, SseEmitter emitter) {
        emittersByUser.computeIfPresent(userId, (id, set) -> {
            set.remove(emitter);
            return set.isEmpty() ? null : set; // Remove a chave quando não há abas ativas (evita memory leak)
        });
    }

    // Métodos que envia o "Bip" para todos os conectados
    public void notifyPendentesUpdate() {
        broadcast("pendentes-update", "UPDATE");
    }

    public void notifyServidoresChanged(String loggedUser) {
        broadcast("servidores-changed", loggedUser);
    }

    // Evento SSE granular para invalidação cirúrgica de caches de domínio/catálogo no Angular
    public void notifyDominioChanged(String dominio) {
        if (dominio != null && !dominio.isBlank()) {
            broadcast("dominio-changed", dominio);
        }
    }
}
