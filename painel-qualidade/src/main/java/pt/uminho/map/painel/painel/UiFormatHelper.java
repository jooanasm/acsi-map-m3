package pt.uminho.map.painel.painel;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Helper disponivel em todos os templates Thymeleaf sob o atributo "ui"
 * para formatacao de datas PT-PT e abreviacao de identificadores longos.
 */
@ControllerAdvice
public class UiFormatHelper {

    @ModelAttribute("ui")
    public UiFormatHelper uiHelper() {
        return this;
    }

    public String dataPt(String iso) {
        return PainelWebController.formatarDataPt(iso);
    }

    public String idCurto(String id) {
        return PainelWebController.encurtarId(id);
    }

    public boolean precisaCopiar(String id) {
        return id != null && id.trim().length() > 12;
    }

    public String nomeEntidade(String codigo) {
        return PainelWebController.nomeEntidade(codigo);
    }
}
