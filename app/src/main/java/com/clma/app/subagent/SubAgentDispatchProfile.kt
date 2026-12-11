package com.clma.app.subagent

/**
 * The five-level sub-agent dispatch posture the device owner picks in Settings → Sub-agents.
 *
 * Replaces the two static number inputs (per-assistant cap + global cap) with a single semantic
 * selector so the user says "how aggressively should the model delegate" instead of tuning raw
 * concurrency numbers.
 *
 * ★拍板：升级默认 = [NEVER]（绝不）— the safest posture; the user opts *out* of delegation
 * deliberately rather than discovering it was on.
 *
 * - [NEVER]: no delegation on the model's own initiative. This is a POSTURE, not a kill switch:
 *   the dispatch tools stay registered and the engine accepts a dispatch, but only when the user
 *   explicitly asks for a sub-agent in the current request. The narrow exception and the most
 *   conservative caps are described by [SubAgentDispatchProfileRules.dispatchGuidance]. A user
 *   who picked "绝不" is saying "don't delegate unless I say so", not "remove the capability" —
 *   otherwise an explicit "派个子代理去查" could never be honoured.
 * - [ASSIST]: conservative. Low caps, short slot wait, tight max_trips/timeout ceilings.
 *   Description tone discourages delegation ("only when your own context cannot fit the work").
 * - [NORMAL]: standard dispatch (global 30, per-assistant 8).
 * - [BURST]: high concurrency. Encourages parallel dispatch in the tool description.
 * - [UNLEASHED]: maximum. Caps at the engine's hard limits, loosest ceilings, aggressive tone.
 */
enum class SubAgentDispatchProfile {
    NEVER,
    ASSIST,
    NORMAL,
    BURST,
    UNLEASHED,
}

/**
 * The concrete limits a [SubAgentDispatchProfile] maps to. Pure data — no Android, no I/O.
 *
 * @property globalCap the all-assistants concurrency ceiling the engine enforces.
 * @property perAssistantCap the per-parent-assistant ceiling.
 * @property slotWaitMs how long an over-cap dispatch queues for a free slot before refusing.
 * @property maxTripsCeiling the upper bound the validator clamps `max_trips` to.
 * @property timeoutCeilingSec the upper bound the validator clamps `timeout_seconds` to.
 * @property descriptionTone which static description template the dispatch tool uses.
 */
data class DispatchCaps(
    val globalCap: Int,
    val perAssistantCap: Int,
    val slotWaitMs: Long,
    val maxTripsCeiling: Int,
    val timeoutCeilingSec: Int,
    val descriptionTone: DescriptionTone,
)

enum class DescriptionTone { NEVER, ASSIST, NORMAL, BURST, UNLEASHED }

/**
 * Pure mapping from a [SubAgentDispatchProfile] to its [DispatchCaps]. Unit-testable on a bare JVM.
 *
 * The [NORMAL] profile allows 8 concurrent runs per assistant, with a global cap of 30.
 */
object SubAgentDispatchProfileRules {

    /**
     * Process-scoped live profile, set by ChatService before tool construction (non-suspend
     * factory reads this). Mirrors [com.clma.app.data.ai.limits.ToolRuntimeLimits] pattern.
     */
    @Volatile private var liveProfile: SubAgentDispatchProfile = SubAgentDispatchProfile.NEVER

    fun setLiveDispatchProfile(p: SubAgentDispatchProfile) { liveProfile = p }
    fun getLiveDispatchProfile(): SubAgentDispatchProfile = liveProfile

    fun caps(profile: SubAgentDispatchProfile): DispatchCaps = when (profile) {
        // NEVER is an on-demand posture, so it needs usable caps. All-zero caps used to break
        // an explicit user request: timeout clamped to 0s, max_trips clamped to 0 (which means
        // unlimited), and a global cap of 0 made the slot wait fail immediately. The caps stay
        // well below NORMAL and keep ASSIST's tight trips/timeout, but a small explicit batch is
        // not artificially crippled — NEVER restricts *initiative*, not the size of a request
        // the user actually made. The standard approval flow still applies to every dispatch.
        SubAgentDispatchProfile.NEVER -> DispatchCaps(4, 4, 30_000L, 8, 300, DescriptionTone.NEVER)
        SubAgentDispatchProfile.ASSIST -> DispatchCaps(4, 1, 10_000L, 8, 300, DescriptionTone.ASSIST)
        SubAgentDispatchProfile.NORMAL -> DispatchCaps(30, 8, 30_000L, 60, 1800, DescriptionTone.NORMAL)
        SubAgentDispatchProfile.BURST -> DispatchCaps(48, 8, 60_000L, 60, 1800, DescriptionTone.BURST)
        SubAgentDispatchProfile.UNLEASHED -> DispatchCaps(64, 16, 120_000L, 60, 3600, DescriptionTone.UNLEASHED)
    }

    /**
     * Guidance for [SubAgentDispatchProfile.NEVER]: no delegation on the model's own
     * initiative, but one narrow, owner-defined exception for an explicit current-turn user
     * request. Kept as a constant so both `dispatchGuidance` and the tests read the same text.
     */
    val NEVER_GUIDANCE: String =
        "Sub-agent dispatch: NEVER — never delegate on your own initiative; do all " +
            "work inline. One narrow exception: when the user explicitly asks in the CURRENT " +
            "request for a sub-agent, delegation, or parallel agents, you may dispatch exactly " +
            "that requested work, once, with this profile's conservative caps; do not expand " +
            "the scope or fan out on your own. The app's standard approval flow still " +
            "applies, and a generic ask to be thorough, work faster, or use another tool is " +
            "NOT such a request. Otherwise never call subagent_dispatch or mission_dispatch."

    private const val HANDOFF_BOUNDARY = " Continuing in a new ordinary chat (交接到新对话) is not delegation. " +
        "Use the handoff draft or tell the user how to open it; never use dispatch as a fallback."

    /** Shared by the runtime policy and both dispatch schemas. */
    fun dispatchGuidance(profile: SubAgentDispatchProfile): String {
        if (!allowsProactiveDispatch(profile)) return NEVER_GUIDANCE + HANDOFF_BOUNDARY
        val posture = when (caps(profile).descriptionTone) {
            DescriptionTone.NEVER -> return NEVER_GUIDANCE
            DescriptionTone.ASSIST ->
                "ASSIST — work inline by default; delegate a focused lookup or review when it " +
                    "materially reduces context load or needs specialist work."
            DescriptionTone.NORMAL ->
                "NORMAL — proactively delegate useful independent research, lookup, or review " +
                    "subtasks; do not wait for the user to request delegation."
            DescriptionTone.BURST ->
                "BURST — prefer parallel delegation: split independent work into focused tasks " +
                    "and use mission_dispatch for a batch, or background subagent_dispatch " +
                    "while you do complementary work."
            DescriptionTone.UNLEASHED ->
                "UNLEASHED — delegation-first: for every substantive task, identify delegable " +
                    "parts and dispatch them before doing the remaining work inline. Delegate " +
                    "even one useful independent subtask; dispatch independent parts in parallel. " +
                    "Keep planning, integration, and final verification in the parent."
        }
        return "Sub-agent dispatch: $posture" + HANDOFF_BOUNDARY + " " +
            "Act on this selection, not merely describe a delegation plan. Trivial replies and " +
            "inseparable tasks may stay inline. Do not duplicate a child's work, create busywork, " +
            "or run concurrent edits to the same files. Before dispatch, assign a non-overlapping " +
            "scope and pass facts already gathered so the child does not rediscover them. " +
            "While it runs, do only complementary work; do not repeat its searches or reads. " +
            "Read and reuse its returned evidence before issuing follow-up calls. If the result " +
            "is truncated, fetch the full run with subagent_get instead of repeating research. " +
            "Follow up only on a named gap, conflicting evidence, changed state, or a required " +
            "safety check; state that reason and check only that part. If it fails, inspect the " +
            "failure before taking over the unfinished scope. Respect tool availability, budgets, " +
            "approval policy, and safety constraints; delegation does not grant extra authority. " +
            "If useful delegation is blocked, state the concrete blocker and continue unblocked work."
    }

    /**
     * Whether the model may delegate on its OWN initiative under [profile]. [NEVER] forbids
     * proactive delegation but still permits an explicit, current-turn user request (see
     * [dispatchGuidance]). Every profile registers the dispatch tools — posture controls how
     * eagerly they are used, not whether the capability exists.
     */
    fun allowsProactiveDispatch(profile: SubAgentDispatchProfile): Boolean =
        profile != SubAgentDispatchProfile.NEVER

    /**
     * The effective per-assistant cap, combining the profile ceiling with the assistant's own
     * [com.clma.app.data.model.Assistant.maxConcurrentSubAgents] field as a further tighten.
     * `min(profile cap, assistant field)` so the assistant can never exceed the profile, but can
     * be more restrictive.
     */
    fun effectivePerAssistantCap(
        profile: SubAgentDispatchProfile,
        assistantCap: Int,
    ): Int = minOf(caps(profile).perAssistantCap, assistantCap)

    /** Clamp [maxTrips] to the profile's ceiling. */
    fun clampMaxTrips(profile: SubAgentDispatchProfile, maxTrips: Int): Int =
        minOf(maxTrips, caps(profile).maxTripsCeiling)

    /** Clamp [timeoutSeconds] to the profile's ceiling. */
    fun clampTimeout(profile: SubAgentDispatchProfile, timeoutSeconds: Int): Int =
        minOf(timeoutSeconds, caps(profile).timeoutCeilingSec)
}
