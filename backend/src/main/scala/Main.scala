package freshtrack

object Main extends cask.Main {
  override def port: Int = 8000
  val allRoutes = Seq(Routes)

  override def main(args: Array[String]): Unit = {
    super.main(args)
    println("Server FreshTrack berjalan di http://localhost:8000")
    println("Tekan ENTER untuk mematikan server...")
    scala.io.StdIn.readLine()
    println("Mematikan server...")
    sys.exit(0)
  }
}