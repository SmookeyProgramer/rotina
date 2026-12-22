SELECT o.tipo, o.inicio FROM itens_organograma i JOIN organogramas o ON i.organograma_id=o.id
WHERE i.categoria_id=? ORDER BY o.inicio;
