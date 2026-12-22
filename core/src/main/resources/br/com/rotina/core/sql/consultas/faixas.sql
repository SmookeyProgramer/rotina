SELECT dia, inicio_min, fim_min FROM faixas_livres
WHERE dia >= ? AND dia < ? ORDER BY dia, inicio_min;
