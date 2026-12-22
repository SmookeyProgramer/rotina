-- @CONFIGURAR
UPDATE configuracoes SET granularidade_min=?, primeiro_dia_semana=? WHERE id=1;
-- @CRIAR_CATEGORIA
INSERT INTO categorias(nome,cor,arquivada,janela_inicio_min,janela_fim_min,bloco_minimo_min,bloco_maximo_min)
VALUES(?,?,?,?,?,?,?);
-- @EDITAR_CATEGORIA
UPDATE categorias SET nome=?,cor=?,arquivada=?,janela_inicio_min=?,janela_fim_min=?,
bloco_minimo_min=?,bloco_maximo_min=? WHERE id=?;
-- @EXCLUIR_CATEGORIA
DELETE FROM categorias WHERE id=?;
-- @REATRIBUIR_FIXOS
UPDATE compromissos_fixos SET categoria_id=? WHERE categoria_id=?;
-- @REATRIBUIR_BLOCOS
UPDATE blocos SET categoria_id=? WHERE categoria_id=? AND compromisso_id IS NULL;
-- @CRIAR_ORGANOGRAMA
INSERT INTO organogramas(tipo,inicio) VALUES(?,?);
-- @LIMPAR_COTAS
DELETE FROM itens_organograma WHERE organograma_id=?;
-- @INCLUIR_COTA
INSERT INTO itens_organograma(organograma_id,categoria_id,cota_min) VALUES(?,?,?);
-- @EXCLUIR_ORGANOGRAMA
DELETE FROM organogramas WHERE id=?;
-- @CRIAR_FIXO
INSERT INTO compromissos_fixos(categoria_id,titulo,dias_mascara,inicio_min,duracao_min,vigente_desde,vigente_ate)
VALUES(?,?,?,?,?,?,?);
-- @EDITAR_FIXO
UPDATE compromissos_fixos SET categoria_id=?,titulo=?,dias_mascara=?,inicio_min=?,duracao_min=?,
vigente_desde=?,vigente_ate=? WHERE id=?;
-- @ENCERRAR_FIXO
UPDATE compromissos_fixos SET vigente_ate=? WHERE id=?;
-- @EXCLUIR_FIXO
DELETE FROM compromissos_fixos WHERE id=?;
-- @LIMPAR_EXCECOES
DELETE FROM excecoes_fixas WHERE compromisso_id=?;
-- @INCLUIR_EXCECAO
INSERT INTO excecoes_fixas(compromisso_id,data_ocorrencia,acao,inicio_min,duracao_min) VALUES(?,?,?,?,?);
-- @CRIAR_BLOCO
INSERT INTO blocos(categoria_id,data_inicio,inicio_min,duracao_min,titulo,descricao,origem,compromisso_id,editado,travado)
VALUES(?,?,?,?,?,?,?,?,?,?);
-- @EDITAR_BLOCO
UPDATE blocos SET categoria_id=?,data_inicio=?,inicio_min=?,duracao_min=?,titulo=?,descricao=?,
origem=?,compromisso_id=?,editado=?,travado=? WHERE id=?;
-- @EXCLUIR_BLOCO
DELETE FROM blocos WHERE id=?;
-- @LIMPAR_PARCELAS
DELETE FROM realizado_diario WHERE bloco_id=?;
-- @INCLUIR_PARCELA
INSERT INTO realizado_diario(bloco_id,dia,minutos,inicio_real,fim_real,fuso) VALUES(?,?,?,?,?,?);
-- @LIMPAR_FAIXAS
DELETE FROM faixas_livres WHERE dia=?;
-- @INCLUIR_FAIXA
INSERT INTO faixas_livres(dia,inicio_min,fim_min) VALUES(?,?,?);
-- @EXCLUIR_ANOTACAO
DELETE FROM anotacoes WHERE dia=?;
-- @INCLUIR_ANOTACAO
INSERT INTO anotacoes(dia,texto) VALUES(?,?);
