"""Prueba funcional de navegador sobre una base de datos de pruebas desechable."""
import base64
import hashlib
import hmac
import os
import time
import unittest

from selenium import webdriver
from selenium.webdriver.chrome.options import Options
from selenium.webdriver.chrome.service import Service
from selenium.webdriver.common.by import By
from selenium.webdriver.support import expected_conditions as espera
from selenium.webdriver.support.ui import WebDriverWait


def generar_codigo(secreto, paso):
    clave = base64.b32decode(secreto + "=" * (-len(secreto) % 8))
    digest = hmac.new(clave, paso.to_bytes(8, "big"), hashlib.sha256).digest()
    inicio = digest[-1] & 15
    numero = int.from_bytes(digest[inicio:inicio + 4], "big") & 0x7FFFFFFF
    return f"{numero % 1000000:06d}"


class AutenticacionSelenium(unittest.TestCase):
    def setUp(self):
        self.base = os.environ.get("SGAI_E2E_WEB", "http://localhost:4200").rstrip("/")
        self.usuario = os.environ["SGAI_E2E_USUARIO"]
        self.password = os.environ["SGAI_E2E_PASSWORD"]
        opciones = Options()
        opciones.add_argument("--headless=new")
        opciones.add_argument("--window-size=1440,1000")
        opciones.set_capability("goog:loggingPrefs", {"browser": "ALL"})
        ruta_driver = os.environ.get("SGAI_CHROMEDRIVER")
        servicio = Service(executable_path=ruta_driver) if ruta_driver else Service()
        self.driver = webdriver.Chrome(options=opciones, service=servicio)
        self.addCleanup(self.driver.quit)
        self.espera = WebDriverWait(self.driver, 20)

    def escribir(self, selector, valor):
        campo = self.espera.until(espera.visibility_of_element_located((By.CSS_SELECTOR, selector)))
        campo.clear()
        campo.send_keys(valor)

    def enviar(self, selector="form button[type=submit]"):
        boton = self.espera.until(espera.element_to_be_clickable((By.CSS_SELECTOR, selector)))
        self.driver.execute_script("arguments[0].scrollIntoView({block: 'center', behavior: 'instant'});", boton)
        boton.click()

    def login(self, password):
        self.escribir('[formControlName="usuario"]', self.usuario)
        self.escribir('[formControlName="password"]', password)
        self.enviar()

    def test_alta_mfa_y_acceso_protegido(self):
        self.driver.get(f"{self.base}/dashboard")
        self.espera.until(espera.url_contains("/login"))
        self.login("ClaveIncorrectaSoloPruebas#1")
        self.espera.until(espera.text_to_be_present_in_element(
            (By.CSS_SELECTOR, "form [role=alert]"), "incorrectos"))
        self.login(self.password)
        self.espera.until(espera.url_contains("/dashboard"))

        violaciones = [evento["message"] for evento in self.driver.get_log("browser")
                       if "Content Security Policy" in evento["message"] and evento["level"] == "SEVERE"]
        self.assertEqual([], violaciones, "El navegador bloqueo recursos por CSP")

        self.driver.get(f"{self.base}/perfil")
        self.escribir("#password-mfa", self.password)
        self.enviar("sgai-perfil-mfa button[type=submit]")
        qr = self.espera.until(espera.visibility_of_element_located((By.CSS_SELECTOR, "sgai-perfil-mfa img")))
        self.espera.until(lambda _: qr.get_property("naturalWidth") > 0)
        self.driver.find_element(By.CSS_SELECTOR, "sgai-perfil-mfa summary").click()
        secreto = self.espera.until(espera.visibility_of_element_located((By.ID, "clave-mfa"))).text
        self.assertFalse(self.driver.find_elements(By.ID, "password-mfa"))
        paso_alta = int(time.time()) // 30 - 1
        self.escribir("#confirmar-mfa", generar_codigo(secreto, paso_alta))
        self.enviar("sgai-perfil-mfa button[type=submit]")
        self.espera.until(espera.url_contains("/login"))

        self.login(self.password)
        self.espera.until(espera.visibility_of_element_located((By.ID, "codigo-mfa")))
        self.assertFalse(self.driver.find_elements(By.CSS_SELECTOR, '[formControlName="password"]'))
        self.escribir("#codigo-mfa", generar_codigo(secreto, paso_alta))
        self.enviar()
        self.espera.until(espera.text_to_be_present_in_element(
            (By.CSS_SELECTOR, "form [role=alert]"), "código nuevo"))
        self.escribir("#codigo-mfa", generar_codigo(secreto, int(time.time()) // 30))
        self.driver.find_element(By.CSS_SELECTOR, '[formControlName="recordarNavegador"]').click()
        self.enviar()
        self.espera.until(espera.url_contains("/dashboard"))
        self.driver.refresh()
        self.espera.until(espera.visibility_of_element_located((By.CSS_SELECTOR, "sgai-dashboard")))
        self.assertIn("/dashboard", self.driver.current_url)
        cookies = self.driver.execute_cdp_cmd("Network.getCookies", {
            "urls": [f"{self.base}/api/v1/auth/login"],
        })["cookies"]
        cookie = next(c for c in cookies if c["name"].startswith("sgai_mfa_navegador_"))
        self.assertTrue(cookie["httpOnly"])
        self.assertGreater(cookie["expires"] - time.time(), 6 * 86400)
        menu = (By.CSS_SELECTOR, "sgai-barra-superior button[aria-expanded]")
        self.espera.until(espera.element_to_be_clickable(menu)).click()
        self.espera.until(lambda driver: driver.find_element(*menu).get_attribute("aria-expanded") == "true")
        salir = (By.XPATH, "//sgai-barra-superior//button[normalize-space(.)='Cerrar sesion']")
        self.espera.until(espera.element_to_be_clickable(salir)).click()
        self.espera.until(espera.url_contains("/login"))
        self.login(self.password)
        self.espera.until(espera.url_contains("/dashboard"))

        violaciones = [evento["message"] for evento in self.driver.get_log("browser")
                       if "Content Security Policy" in evento["message"] and evento["level"] == "SEVERE"]
        self.assertEqual([], violaciones, "El navegador bloqueo recursos por CSP durante el alta MFA")


if __name__ == "__main__":
    unittest.main(verbosity=2)
