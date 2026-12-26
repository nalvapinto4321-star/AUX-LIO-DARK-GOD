using System;
using System.Text;

namespace PulseHud.Core
{
    public enum PlayStyle
    {
        Balanced,
        Rush,
        Precision,
        Control
    }

    public enum ScreenProfile
    {
        Compact360Dp,
        Standard,
        Wide
    }

    public sealed record SensitivityResult(
        int General,
        int RedDot,
        int Scope2x,
        int Scope4x,
        int Sniper,
        int SuggestedFirePercent,
        string ErgonomicsNote
    );

    /// <summary>
    /// Calculadora de calibração de toque/sensibilidade (faixa 100–200)
    /// e tamanho sugerido do botão de disparo (35%–59%) sem alterar DPI do sistema.
    /// </summary>
    public sealed class SensitivityCalculator
    {
        public const int MinSensitivity = 100;
        public const int MaxSensitivity = 200;
        public const int MinFireSizePercent = 35;
        public const int MaxFireSizePercent = 59;

        public SensitivityResult Calculate(int baseGeneral, PlayStyle style, ScreenProfile screen)
        {
            int clampedBase = Math.Clamp(baseGeneral, MinSensitivity, MaxSensitivity);

            (float multiplier, int fireBias) = style switch
            {
                PlayStyle.Rush => (1.08f, 43),
                PlayStyle.Precision => (0.92f, 52),
                PlayStyle.Control => (0.96f, 55),
                _ => (1.00f, 47)
            };

            (int screenAdj, int fireDelta) = screen switch
            {
                ScreenProfile.Compact360Dp => (6, -3),
                ScreenProfile.Wide => (-6, 3),
                _ => (0, 0)
            };

            int general = ClampSensitivity((int)MathF.Round(clampedBase * multiplier) + screenAdj);
            int redDot = ClampSensitivity((int)MathF.Round(general * 0.93f));
            int scope2x = ClampSensitivity((int)MathF.Round(general * 0.84f));
            int scope4x = ClampSensitivity((int)MathF.Round(general * 0.75f));
            int sniper = ClampSensitivity((int)MathF.Round(general * 0.62f));

            int fireSize = Math.Clamp(fireBias + fireDelta, MinFireSizePercent, MaxFireSizePercent);

            string note = fireSize switch
            {
                <= 41 => "Compacto para puxadas rápidas com o polegar",
                <= 50 => "Equilíbrio ideal entre alcance e área de clique",
                _ => "Área ampliada para reduzir erros de toque"
            };

            return new SensitivityResult(general, redDot, scope2x, scope4x, sniper, fireSize, note);
        }

        public string FormatForClipboard(SensitivityResult result, string styleName, int fireSize)
        {
            var sb = new StringBuilder();
            sb.AppendLine($"PulseHUD • Perfil {styleName}");
            sb.AppendLine($"Geral: {result.General}");
            sb.AppendLine($"Red Dot: {result.RedDot}");
            sb.AppendLine($"Mira 2x: {result.Scope2x}");
            sb.AppendLine($"Mira 4x: {result.Scope4x}");
            sb.AppendLine($"AWM / Precisão: {result.Sniper}");
            sb.Append($"Botão de disparo: {Math.Clamp(fireSize, MinFireSizePercent, MaxFireSizePercent)}%");
            return sb.ToString();
        }

        private static int ClampSensitivity(int value) =>
            Math.Clamp(value, MinSensitivity, MaxSensitivity);
    }
}
