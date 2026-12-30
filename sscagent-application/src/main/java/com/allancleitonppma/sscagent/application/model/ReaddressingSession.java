package com.allancleitonppma.sscagent.application.model;

import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.domain.model.warehouse.ReaddressingMove;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sessão de reendereçamento de uma câmara: a foto carregada,
 * as trocas feitas pelo usuário e a lista de movimentos que
 * vira relatório para executar no SAG.
 *
 * Nada aqui grava no estoque: é planejamento sobre a foto.
 */
public class ReaddressingSession {

    private final ChamberView view;
    private final Map<ChamberView.PositionKey, List<Pallet>> positions;
    private final Deque<Map<ChamberView.PositionKey, List<Pallet>>> history = new ArrayDeque<>();
    private final List<String> plannedOrder = new ArrayList<>();


    /** Paletes suspensos pelo Ctrl+clique, na ordem em que foram pegos. */
    private final Deque<ChamberView.PositionKey> suspended = new ArrayDeque<>();

    public ReaddressingSession(ChamberView view) {
        this.view = view;
        this.positions = new HashMap<>();
        view.palletsByPosition().forEach((key, pallets) ->
                positions.put(key, new ArrayList<>(pallets)));
    }

    public ChamberView view() {
        return view;
    }

    public List<Pallet> palletsAt(ChamberView.PositionKey key) {
        return positions.getOrDefault(key, List.of());
    }

    /**
     * Move o palete da origem para o destino. Se o destino
     * estiver ocupado, os dois trocam de lugar. Posição com
     * conflito, mais de um palete, não participa.
     */
    public boolean moveOrSwap(ChamberView.PositionKey from,
                              ChamberView.PositionKey to) {
        if (from.equals(to)) {
            return false;
        }
        List<Pallet> origin = palletsAt(from);
        List<Pallet> target = palletsAt(to);
        if (origin.size() != 1 || target.size() > 1) {
            return false;
        }

        List<ReaddressingMove> moves = new ArrayList<>();
        moves.add(moveOf(origin.get(0), from, to));
        if (!target.isEmpty()) {
            moves.add(moveOf(target.get(0), to, from));
        }

        history.push(snapshotPositions());
        positions.put(from, new ArrayList<>(target));
        positions.put(to, new ArrayList<>(origin));

        for (ReaddressingMove move : moves) {
            if (!plannedOrder.contains(move.palletId())) {
                plannedOrder.add(move.palletId());
            }
        }
        prunePlannedOrder();

        return true;

    }


    /**
     * Suspende o palete da posição, ou tira ele da pilha se já
     * estiver suspenso. Só posição com exatamente um palete
     * suspende: vazia não tem o que pegar e conflito não participa.
     *
     * @return true se a pilha mudou
     */
    public boolean toggleSuspended(ChamberView.PositionKey key) {
        if (suspended.remove(key)) {
            return true;
        }
        if (palletsAt(key).size() != 1) {
            return false;
        }
        suspended.push(key);
        return true;
    }

    /** Posições suspensas, para a tela pintar o destaque. */
    public Set<ChamberView.PositionKey> suspendedPositions() {
        return Set.copyOf(suspended);
    }

    /** Cancela todos os suspensos de uma vez, o Esc da tela. */
    public void clearSuspended() {
        suspended.clear();
    }

    /**
     * Desce o último palete suspenso para a posição clicada.
     * No modo suspenso o destino precisa estar vazio: aqui não
     * há troca, diferente do arrastar.
     *
     * @return a origem de onde o palete saiu, ou null se nada desceu
     */
    public ChamberView.PositionKey dropSuspended(ChamberView.PositionKey to) {
        if (suspended.isEmpty() || !palletsAt(to).isEmpty()) {
            return null;
        }
        ChamberView.PositionKey from = suspended.peek();
        if (!moveOrSwap(from, to)) {
            return null;
        }
        suspended.pop();
        return from;
    }


    /**
     * Entrega o palete da posição para a camada entre câmaras.
     * A posição fica vazia nesta sessão.
     *
     * @return o palete, ou null se a posição não tinha exatamente um
     */
    public Pallet takePallet(ChamberView.PositionKey key) {
        List<Pallet> pallets = palletsAt(key);
        if (pallets.size() != 1) {
            return null;
        }
        positions.put(key, new ArrayList<>());
        return pallets.get(0);
    }

    /**
     * Recebe um palete vindo de outra câmara numa posição vazia.
     *
     * @return true se recebeu
     */
    public boolean placePallet(ChamberView.PositionKey key, Pallet pallet) {
        if (!palletsAt(key).isEmpty()) {
            return false;
        }
        positions.put(key, new ArrayList<>(List.of(pallet)));
        return true;
    }

    /** Foto das posições, para o histórico único da workspace. */
    public Map<ChamberView.PositionKey, List<Pallet>> snapshot() {
        return snapshotPositions();
    }

    /** Restaura uma foto tirada por {@link #snapshot()}. */
    public void restore(Map<ChamberView.PositionKey, List<Pallet>> snapshot) {
        positions.clear();
        snapshot.forEach((key, pallets) ->
                positions.put(key, new ArrayList<>(pallets)));
    }

    /** Endereço completo da posição, no formato do SAG. */
    public String address(ChamberView.PositionKey key) {
        return addressOf(key);
    }

    /** Posições da foto original, para a workspace montar os movimentos. */
    public Map<ChamberView.PositionKey, List<Pallet>> originalPositions() {
        return view.palletsByPosition();
    }

    /** Posições atuais do planejamento. */
    public Map<ChamberView.PositionKey, List<Pallet>> currentPositions() {
        return positions;
    }


    public boolean undo() {
        if (history.isEmpty()) {
            return false;
        }
        Map<ChamberView.PositionKey, List<Pallet>> snapshot =
                history.pop();
        positions.clear();
        snapshot.forEach((key, pallets) ->
                positions.put(key, new ArrayList<>(pallets)));
        prunePlannedOrder();
        return true;
    }

    private Map<ChamberView.PositionKey, List<Pallet>>
    snapshotPositions() {
        Map<ChamberView.PositionKey, List<Pallet>> snapshot =
                new HashMap<>();
        positions.forEach((key, pallets) ->
                snapshot.put(key, new ArrayList<>(pallets)));
        return snapshot;
    }

    public void clear() {
        positions.clear();
        view.palletsByPosition().forEach((key, pallets) ->
                positions.put(key, new ArrayList<>(pallets)));
        history.clear();

        plannedOrder.clear();

        suspended.clear();
    }

    /**
     * Movimentos líquidos: cada palete que não está mais na
     * posição da foto original, da origem para onde está agora.
     * Palete que foi e voltou não aparece.
     */
    public List<ReaddressingMove> moves() {
        Map<String, ChamberView.PositionKey> originalByPallet =
                new HashMap<>();
        view.palletsByPosition().forEach((key, pallets) ->
                pallets.forEach(pallet ->
                        originalByPallet.put(pallet.getPalletID(), key)));

        List<ReaddressingMove> moves = new ArrayList<>();
        positions.forEach((key, pallets) ->
                pallets.forEach(pallet -> {
                    ChamberView.PositionKey original =
                            originalByPallet.get(pallet.getPalletID());
                    if (original != null && !original.equals(key)) {
                        moves.add(moveOf(pallet, original, key));
                    }
                }));
        moves.sort(java.util.Comparator.comparingInt(move -> plannedOrder.indexOf(move.palletId())));
        return moves;
    }

    /** Posições cujo ocupante difere da foto original. */
    public Set<ChamberView.PositionKey> movedPositions() {
        Set<ChamberView.PositionKey> moved = new java.util.HashSet<>();
        Set<ChamberView.PositionKey> all = new java.util.HashSet<>();
        all.addAll(view.palletsByPosition().keySet());
        all.addAll(positions.keySet());
        for (ChamberView.PositionKey key : all) {
            List<String> before = view.palletsAt(
                            key.street(), key.level(), key.depth()).stream()
                    .map(Pallet::getPalletID)
                    .toList();
            List<String> now = palletsAt(key).stream()
                    .map(Pallet::getPalletID)
                    .toList();
            if (!before.equals(now)) {
                moved.add(key);
            }
        }
        return moved;
    }

    private ReaddressingMove moveOf(Pallet pallet,
                                    ChamberView.PositionKey from,
                                    ChamberView.PositionKey to) {
        return new ReaddressingMove(
                pallet.getPalletID(),
                pallet.getProductCode(),
                addressOf(from),
                addressOf(to));
    }

    private String addressOf(ChamberView.PositionKey key) {
        return String.format("%sR%02dA%02d%s",
                view.chamber().code(),
                key.street(), key.level(), key.depth());
    }

    private ChamberView.PositionKey keyOf(String address) {
        int street = Integer.parseInt(address.substring(6, 8));
        int level = Integer.parseInt(address.substring(9, 11));
        String depth = address.substring(11);
        return new ChamberView.PositionKey(street, level, depth);
    }

    private void prunePlannedOrder() {
        java.util.Set<String> movedIds = new java.util.HashSet<>();
        for (ReaddressingMove move : moves()) {
            movedIds.add(move.palletId());
        }
        plannedOrder.removeIf(id -> !movedIds.contains(id));
    }



}