package com.allancleitonppma.sscagent.application.model;

import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.domain.model.warehouse.ReaddressingMove;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Camada entre câmaras do reendereçamento: guarda a pilha de
 * suspensos, o histórico e a lista de movimentos do planejamento
 * inteiro, acima das sessões de cada câmara.
 *
 * As sessões continuam cuidando só das posições da própria
 * câmara; quem coordena palete atravessando de uma para outra
 * é esta classe. Nada aqui grava no estoque: é planejamento.
 */
public class ReaddressingWorkspace {

    /** Um palete suspenso, com a câmara de onde ele vai sair. */
    public record Suspended(ReaddressingSession session,
                            ChamberView.PositionKey key) {
    }

    private final List<ReaddressingSession> sessions;

    private final Deque<Suspended> suspended = new ArrayDeque<>();

    private final Deque<Map<ReaddressingSession,
            Map<ChamberView.PositionKey, List<Pallet>>>> history = new ArrayDeque<>();

    private final List<String> plannedOrder = new ArrayList<>();

    public ReaddressingWorkspace(List<ReaddressingSession> sessions) {
        this.sessions = List.copyOf(sessions);
    }

    public List<ReaddressingSession> sessions() {
        return sessions;
    }

    /**
     * Suspende o palete da posição, ou tira ele da pilha se já
     * estiver suspenso. A pilha é única para todas as câmaras.
     */
    public boolean toggleSuspended(ReaddressingSession session,
                                   ChamberView.PositionKey key) {
        Suspended candidate = new Suspended(session, key);
        if (suspended.remove(candidate)) {
            return true;
        }
        if (session.palletsAt(key).size() != 1) {
            return false;
        }
        suspended.push(candidate);
        return true;
    }

    /** Posições suspensas de uma câmara, para pintar o destaque. */
    public Set<ChamberView.PositionKey> suspendedPositions(
            ReaddressingSession session) {
        Set<ChamberView.PositionKey> keys = new HashSet<>();
        for (Suspended item : suspended) {
            if (item.session() == session) {
                keys.add(item.key());
            }
        }
        return keys;
    }

    /** Cancela todos os suspensos de uma vez, o Esc da tela. */
    public void clearSuspended() {
        suspended.clear();
    }

    /**
     * Desce o último palete suspenso para a posição clicada,
     * mesmo que ela fique em outra câmara. O destino precisa
     * estar vazio: no modo suspenso não há troca.
     *
     * @return de onde o palete saiu, ou null se nada desceu
     */
    public Suspended dropSuspended(ReaddressingSession targetSession,
                                   ChamberView.PositionKey to) {
        if (suspended.isEmpty()
                || !targetSession.palletsAt(to).isEmpty()) {
            return null;
        }
        Suspended from = suspended.peek();
        if (from.session() == targetSession) {
            // Mesma câmara: o caminho que já funcionava.
            pushHistory();
            if (from.session().moveOrSwap(from.key(), to)) {
                suspended.pop();
                registerPlanned(from.session().palletsAt(to));
                return from;
            }
            history.pop();
            return null;
        }
        Pallet pallet = from.session().palletsAt(from.key())
                .stream().findFirst().orElse(null);
        if (pallet == null) {
            return null;
        }
        pushHistory();
        from.session().takePallet(from.key());
        targetSession.placePallet(to, pallet);
        suspended.pop();
        registerPlanned(List.of(pallet));
        return from;
    }

    /**
     * Arrastar dentro da câmara, passando pela workspace para
     * o histórico e a ordem planejada serem únicos.
     */
    public boolean moveOrSwap(ReaddressingSession session,
                              ChamberView.PositionKey from,
                              ChamberView.PositionKey to) {
        pushHistory();
        if (!session.moveOrSwap(from, to)) {
            history.pop();
            return false;
        }
        registerPlanned(session.palletsAt(from));
        registerPlanned(session.palletsAt(to));
        return true;
    }

    /** Desfaz o último movimento, de qualquer câmara. */
    public boolean undo() {
        if (history.isEmpty()) {
            return false;
        }
        Map<ReaddressingSession,
                Map<ChamberView.PositionKey, List<Pallet>>> snapshot =
                history.pop();
        snapshot.forEach(ReaddressingSession::restore);
        prunePlannedOrder();
        return true;
    }

    /** Volta o planejamento inteiro para a foto original. */
    public void clear() {
        sessions.forEach(ReaddressingSession::clear);
        suspended.clear();
        history.clear();
        plannedOrder.clear();
    }

    /**
     * Movimentos líquidos de todas as câmaras: cada palete que
     * não está mais no endereço da foto original, na ordem em
     * que foi planejado. Palete que foi e voltou não aparece.
     */
    public List<ReaddressingMove> moves() {
        Map<String, String> originalAddress = new HashMap<>();
        Map<String, Pallet> palletById = new HashMap<>();
        for (ReaddressingSession session : sessions) {
            session.originalPositions().forEach((key, pallets) ->
                    pallets.forEach(pallet -> {
                        originalAddress.put(pallet.getPalletID(),
                                session.address(key));
                        palletById.put(pallet.getPalletID(), pallet);
                    }));
        }
        List<ReaddressingMove> moves = new ArrayList<>();
        for (ReaddressingSession session : sessions) {
            session.currentPositions().forEach((key, pallets) ->
                    pallets.forEach(pallet -> {
                        String original =
                                originalAddress.get(pallet.getPalletID());
                        String now = session.address(key);
                        if (original != null && !original.equals(now)) {
                            moves.add(new ReaddressingMove(
                                    pallet.getPalletID(),
                                    pallet.getProductCode(),
                                    original, now));
                        }
                    }));
        }
        moves.sort(java.util.Comparator.comparingInt(
                move -> plannedOrder.indexOf(move.palletId())));
        return moves;
    }

    private void pushHistory() {
        Map<ReaddressingSession,
                Map<ChamberView.PositionKey, List<Pallet>>> snapshot =
                new HashMap<>();
        for (ReaddressingSession session : sessions) {
            snapshot.put(session, session.snapshot());
        }
        history.push(snapshot);
    }

    private void registerPlanned(List<Pallet> pallets) {
        for (Pallet pallet : pallets) {
            if (!plannedOrder.contains(pallet.getPalletID())) {
                plannedOrder.add(pallet.getPalletID());
            }
        }
        prunePlannedOrder();
    }

    private void prunePlannedOrder() {
        Set<String> movedIds = new HashSet<>();
        for (ReaddressingMove move : moves()) {
            movedIds.add(move.palletId());
        }
        plannedOrder.removeIf(id -> !movedIds.contains(id));
    }
}