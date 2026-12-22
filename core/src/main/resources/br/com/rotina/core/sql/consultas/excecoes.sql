SELECT compromisso_id, data_ocorrencia, acao, inicio_min, duracao_min FROM excecoes_fixas
WHERE data_ocorrencia >= ? AND data_ocorrencia < ? ORDER BY data_ocorrencia, compromisso_id;
