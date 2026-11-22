/**
 * Життєвий цикл файлової операції — шаблон State: контекст
 * {@link io.github.spellmaster.shell.server.operation.state.OperationLifecycle} і по класу на кожен стан
 * ({@link io.github.spellmaster.shell.common.model.OperationState}).
 *
 * <pre>
 * створена ──start──▶ виконується ──complete──▶ завершена
 *    │                    │   └────complete з помилками, fail──▶ завершена з помилкою
 *    └──────cancel────────┴─────cancel──▶ скасована
 * </pre>
 */
package io.github.spellmaster.shell.server.operation.state;
