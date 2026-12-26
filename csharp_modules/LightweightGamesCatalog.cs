using System;
using System.Collections.Generic;
using System.Linq;

namespace PulseHud.Core
{
    public enum GameCategory
    {
        All,
        Reflex,
        Memory,
        Speed
    }

    public enum GameSizeFilter
    {
        All,
        SmallUnder25Mb,
        Medium25To60Mb
    }

    public enum GameDownloadStatus
    {
        Available,
        Downloading,
        Paused,
        Installed
    }

    public sealed class LightweightGameEntry
    {
        public string Id { get; init; } = string.Empty;
        public string Title { get; init; } = string.Empty;
        public string Description { get; init; } = string.Empty;
        public GameCategory Category { get; init; }
        public int SizeMb { get; init; }
        public float Rating { get; init; }
        public GameDownloadStatus Status { get; set; } = GameDownloadStatus.Available;
        public float Progress { get; set; }
    }

    /// <summary>
    /// Catálogo e gerenciador de filtro/progresso para mini-games leves.
    /// </summary>
    public sealed class LightweightGamesCatalog
    {
        private readonly List<LightweightGameEntry> _games;

        public LightweightGamesCatalog()
        {
            _games = new List<LightweightGameEntry>
            {
                new()
                {
                    Id = "mira_reflexa",
                    Title = "Mira Reflexa",
                    Description = "Acerte alvos neon em 15s para aquecer tempo de reação e precisão de toque.",
                    Category = GameCategory.Reflex,
                    SizeMb = 16,
                    Rating = 4.9f,
                    Status = GameDownloadStatus.Installed,
                    Progress = 1f
                },
                new()
                {
                    Id = "matriz_neon",
                    Title = "Matriz Neon",
                    Description = "Memorize sequências luminosas em grade 3x3 e treine foco sob pressão.",
                    Category = GameCategory.Memory,
                    SizeMb = 22,
                    Rating = 4.8f
                },
                new()
                {
                    Id = "pulso_rush",
                    Title = "Pulso Rush",
                    Description = "Toque nas faixas ativas no ritmo certo para manter combo máximo.",
                    Category = GameCategory.Speed,
                    SizeMb = 34,
                    Rating = 4.7f
                },
                new()
                {
                    Id = "alvo_micro",
                    Title = "Alvo Micro Pro",
                    Description = "Versão rápida focada em alvos reduzidos para treinar cliques curtos.",
                    Category = GameCategory.Reflex,
                    SizeMb = 29,
                    Rating = 4.6f
                },
                new()
                {
                    Id = "memoria_cyber",
                    Title = "Código Cyber",
                    Description = "Padrões alternados em alta velocidade com progressão leve offline.",
                    Category = GameCategory.Memory,
                    SizeMb = 44,
                    Rating = 4.8f
                },
                new()
                {
                    Id = "sprint_120",
                    Title = "Sprint 120",
                    Description = "Desafio curto de toque alternado com medidor de resposta em ms.",
                    Category = GameCategory.Speed,
                    SizeMb = 19,
                    Rating = 4.9f
                }
            };
        }

        public IReadOnlyList<LightweightGameEntry> Filter(GameCategory category, GameSizeFilter sizeFilter)
        {
            return _games.Where(game =>
            {
                bool matchesCategory = category == GameCategory.All || game.Category == category;
                bool matchesSize = sizeFilter switch
                {
                    GameSizeFilter.SmallUnder25Mb => game.SizeMb < 25,
                    GameSizeFilter.Medium25To60Mb => game.SizeMb is >= 25 and <= 60,
                    _ => true
                };
                return matchesCategory && matchesSize;
            }).ToList();
        }

        public void AdvanceDownload(string gameId, float step)
        {
            var game = _games.FirstOrDefault(g => g.Id == gameId);
            if (game == null || game.Status == GameDownloadStatus.Installed) return;

            game.Status = GameDownloadStatus.Downloading;
            game.Progress = Math.Clamp(game.Progress + step, 0f, 1f);
            if (game.Progress >= 1f)
            {
                game.Status = GameDownloadStatus.Installed;
            }
        }

        public void PauseOrReset(string gameId, bool reset)
        {
            var game = _games.FirstOrDefault(g => g.Id == gameId);
            if (game == null) return;

            if (reset)
            {
                game.Status = GameDownloadStatus.Available;
                game.Progress = 0f;
            }
            else if (game.Status == GameDownloadStatus.Downloading)
            {
                game.Status = GameDownloadStatus.Paused;
            }
        }
    }
}
