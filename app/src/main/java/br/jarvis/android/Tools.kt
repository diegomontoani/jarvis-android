package br.jarvis.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Lista fechada de ações. Tudo começa desligado, como no Jarvis do Windows. */
class Tools(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    private fun allowed(p: String) = prefs.getBoolean("perm_$p", false)
    private fun off() = JSONObject().put("ok", false)
        .put("erro", "Essa ação está desligada nas permissões.")
    private fun ok() = JSONObject().put("ok", true)

    private val pasta: File
        get() = (ctx.getExternalFilesDir("Jarvis") ?: ctx.filesDir).also { it.mkdirs() }

    private fun safeName(n: String) =
        n.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "arquivo" }

    private fun launch(i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    private fun apps(): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .sortedBy { it.first.lowercase() }
    }

    fun run(name: String, a: JSONObject): JSONObject = when (name) {
        "data_e_hora" -> ok().put(
            "agora",
            SimpleDateFormat("EEEE, dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date())
        )

        "listar_apps" -> if (!allowed("apps")) off() else ok().put(
            "apps", JSONArray(apps().map { it.first })
        )

        "abrir_app" -> if (!allowed("apps")) off() else {
            val q = a.optString("nome").lowercase()
            val hit = apps().firstOrNull { it.first.lowercase().contains(q) }
            val i = hit?.let { ctx.packageManager.getLaunchIntentForPackage(it.second) }
            if (i == null) JSONObject().put("ok", false).put("erro", "App não encontrado.")
            else { launch(i); ok().put("aberto", hit.first) }
        }

        "abrir_site" -> if (!allowed("web")) off() else {
            var u = a.optString("endereco")
            if (!u.startsWith("http")) u = "https://$u"
            launch(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
            ok()
        }

        "pesquisar" -> if (!allowed("web")) off() else {
            val q = Uri.encode(a.optString("consulta"))
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$q")))
            ok()
        }

        // Abre o app de e-mail com o rascunho pronto. Quem envia é você.
        "preparar_email" -> if (!allowed("email")) off() else {
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
                .putExtra(Intent.EXTRA_EMAIL, arrayOf(a.optString("para")))
                .putExtra(Intent.EXTRA_SUBJECT, a.optString("assunto"))
                .putExtra(Intent.EXTRA_TEXT, a.optString("texto"))
            launch(i)
            ok().put("obs", "Rascunho aberto. O envio é manual.")
        }

        "listar_arquivos" -> if (!allowed("ler")) off() else ok().put(
            "arquivos", JSONArray(pasta.list()?.toList() ?: emptyList<String>())
        )

        "ler_arquivo" -> if (!allowed("ler")) off() else {
            val f = File(pasta, safeName(a.optString("nome")))
            if (!f.exists()) JSONObject().put("ok", false).put("erro", "Arquivo não existe.")
            else ok().put("conteudo", f.readText().take(20000))
        }

        // Nunca sobrescreve um arquivo que já existe.
        "criar_arquivo" -> if (!allowed("gravar")) off() else {
            val f = File(pasta, safeName(a.optString("nome")))
            if (f.exists()) JSONObject().put("ok", false).put("erro", "Já existe um arquivo com esse nome.")
            else { f.writeText(a.optString("conteudo")); ok().put("criado", f.name) }
        }

        else -> JSONObject().put("ok", false).put("erro", "Ação desconhecida.")
    }

    companion object {
        private fun decl(name: String, desc: String, vararg props: String): JSONObject {
            val p = JSONObject()
            props.forEach {
                p.put(it, JSONObject().put("type", "STRING"))
            }
            val d = JSONObject().put("name", name).put("description", desc)
            if (props.isNotEmpty()) {
                d.put(
                    "parameters", JSONObject().put("type", "OBJECT").put("properties", p)
                        .put("required", JSONArray(props.toList()))
                )
            }
            return d
        }

        fun declarations(): JSONArray = JSONArray().put(
            JSONObject().put(
                "functionDeclarations", JSONArray()
                    .put(decl("data_e_hora", "Diz a data e a hora atuais."))
                    .put(decl("listar_apps", "Lista os aplicativos instalados no celular."))
                    .put(decl("abrir_app", "Abre um aplicativo pelo nome.", "nome"))
                    .put(decl("abrir_site", "Abre um endereço de site no navegador.", "endereco"))
                    .put(decl("pesquisar", "Pesquisa um assunto no Google.", "consulta"))
                    .put(decl("preparar_email", "Deixa um e-mail pronto para o usuário revisar e enviar. Nunca envia.", "para", "assunto", "texto"))
                    .put(decl("listar_arquivos", "Lista os arquivos da pasta do Jarvis."))
                    .put(decl("ler_arquivo", "Lê um arquivo de texto da pasta do Jarvis.", "nome"))
                    .put(decl("criar_arquivo", "Cria um arquivo de texto novo na pasta do Jarvis.", "nome", "conteudo"))
            )
        )
    }
}
