package com.marcosdev7.investimentos.service;

import com.marcosdev7.investimentos.dto.AtivoMercadoDTO;
import com.marcosdev7.investimentos.dto.IndicadoresMercadoDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MercadoDadosServiceTest {

    @Test
    @DisplayName("Deve interpretar séries do Banco Central (Selic/CDI/IPCA) e cotação B3 com cálculo de desconto e DY")
    void deveInterpretarBcbEYahooFinance() {
        MercadoDadosService service = new MercadoDadosService() {
            @Override
            protected String executarGetTexto(String url) {
                if (url.contains("sgs.432")) return "[{\"data\":\"03/12/2026\",\"valor\":\"14.25\"}]";
                if (url.contains("sgs.4389")) return "[{\"data\":\"03/12/2026\",\"valor\":\"14.15\"}]";
                if (url.contains("sgs.433")) return "[{\"data\":\"03/12/2026\",\"valor\":\"0.42\"}]";
                if (url.contains("MXRF11.SA")) {
                    return """
                           {"chart":{"result":[{"meta":{"regularMarketPrice":9.00,"fiftyTwoWeekHigh":10.50},"events":{"dividends":{"1":{"amount":0.09},"2":{"amount":0.09}}}}]}}
                           """;
                }
                if (url.contains("BBAS3.SA")) {
                    return """
                           {"chart":{"result":[{"meta":{"regularMarketPrice":24.00,"fiftyTwoWeekHigh":29.00},"events":{"dividends":{"1":{"amount":1.00},"2":{"amount":1.10}}}}]}}
                           """;
                }
                return null;
            }
        };

        IndicadoresMercadoDTO ind = service.obterIndicadoresBcb();
        assertThat(ind.selicMetaAnual()).isEqualByComparingTo("14.25");
        assertThat(ind.cdiAnual()).isEqualByComparingTo("14.15");
        assertThat(ind.ipcaMensal()).isEqualByComparingTo("0.42");

        AtivoMercadoDTO fii = service.consultarAtivoB3("MXRF11");
        assertThat(fii).isNotNull();
        assertThat(fii.classe()).isEqualTo("FIIs");
        assertThat(fii.precoAtual()).isEqualByComparingTo("9.00");
        assertThat(fii.variacao52SemPct()).isEqualByComparingTo("-14.3");
        assertThat(fii.dividendYield12m()).isEqualByComparingTo("2.00");
        assertThat(fii.sinal()).contains("Desconto");
        assertThat(fii.precoTetoBarsi()).isEqualByComparingTo("3.00");
        assertThat(fii.setorBarsi()).contains("FII");
        assertThat(fii.recomendacaoCompra()).isEqualTo("BOM PARA COMPRAR");

        AtivoMercadoDTO bbas3 = service.consultarAtivoB3("BBAS3");
        assertThat(bbas3).isNotNull();
        assertThat(bbas3.classe()).isEqualTo("Ações / ETFs");
        assertThat(bbas3.setorBarsi()).isEqualTo("BESST • Bancos");
        assertThat(bbas3.precoTetoBarsi()).isEqualByComparingTo("35.00");
        assertThat(bbas3.margemBarsiPct()).isPositive();
        assertThat(bbas3.recomendacaoCompra()).isEqualTo("COMPRA FORTE");

        assertThat(MercadoDadosService.classificarTickerB3("CPTS11")).isEqualTo("FIIs");
        assertThat(MercadoDadosService.classificarTickerB3("TAEE11")).isEqualTo("Ações / ETFs");
        assertThat(MercadoDadosService.classificarTickerB3("IVVB11")).isEqualTo("Ações / ETFs");
    }
}
