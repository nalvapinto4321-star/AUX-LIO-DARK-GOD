using System;
using System.Collections.Generic;
using System.Linq;

namespace PulseHud.Core
{
    public enum PerformanceProfileId
    {
        Balanced,
        Competitive,
        Ultra120
    }

    public sealed record PerformanceProfile(
        PerformanceProfileId Id,
        string Title,
        string Subtitle,
        int TargetFps,
        string AnimationScaleNote
    );

    public enum UtilitySwitchId
    {
        KeepScreenAwake,
        ReduceUiMotion,
        HighContrastHud,
        TouchHapticPulse,
        FrameMonitor,
        AutoCacheGuard
    }

    public sealed record UtilitySwitchState(
        UtilitySwitchId Id,
        string Title,
        string Description,
        string ScopeBadge,
        bool Enabled
    );

    /// <summary>
    /// Gerencia perfis de desempenho de interface e módulos seguros do próprio app.
    /// Não modifica arquivos protegidos de jogos nem ultrapassa o limite físico da tela.
    /// </summary>
    public sealed class PerformanceProfileManager
    {
        public IReadOnlyList<PerformanceProfile> Profiles { get; } = new[]
        {
            new PerformanceProfile(
                PerformanceProfileId.Balanced,
                "Equilibrado",
                "Estabilidade térmica e consumo moderado",
                60,
                "Transições padrão"
            ),
            new PerformanceProfile(
                PerformanceProfileId.Competitive,
                "Competitivo",
                "Foco em fluidez de painel e leitura rápida",
                90,
                "Animações enxutas"
            ),
            new PerformanceProfile(
                PerformanceProfileId.Ultra120,
                "Turbo 120",
                "Meta visual de 120 FPS (limitada ao Hz real)",
                120,
                "HUD ultra responsivo"
            )
        };

        /// <summary>
        /// Calcula o FPS alvo efetivo respeitando o teto físico do display do dispositivo.
        /// </summary>
        public int GetEffectiveTargetFps(PerformanceProfileId profileId, int maxHardwareHz)
        {
            int desired = Profiles.FirstOrDefault(p => p.Id == profileId)?.TargetFps ?? 60;
            int safeHardwareCap = Math.Max(60, maxHardwareHz);
            return Math.Min(desired, safeHardwareCap);
        }

        /// <summary>
        /// Cria a configuração inicial de switches (verde/vermelho) com escopo transparente.
        /// </summary>
        public List<UtilitySwitchState> CreateDefaultSwitches() => new()
        {
            new(UtilitySwitchId.KeepScreenAwake, "Manter tela ativa",
                "Impede bloqueio de tela enquanto o painel estiver aberto.", "API REAL", true),
            new(UtilitySwitchId.ReduceUiMotion, "Modo movimento enxuto",
                "Reduz animações internas do painel para resposta mais direta.", "UI APP", false),
            new(UtilitySwitchId.HighContrastHud, "Bordas neon reforçadas",
                "Aumenta o brilho das bordas para leitura em ambientes claros.", "VISUAL", true),
            new(UtilitySwitchId.TouchHapticPulse, "Pulso tátil no toque",
                "Ativa vibração leve nos controles e na área de calibração.", "HÁPTICO", true),
            new(UtilitySwitchId.FrameMonitor, "Telemetria contínua",
                "Atualiza uso de RAM e quadros do painel em tempo real.", "AO VIVO", true),
            new(UtilitySwitchId.AutoCacheGuard, "Proteção de cache local",
                "Destaca alerta quando o cache temporário do app cresce demais.", "SEGURO", false)
        };
    }
}
